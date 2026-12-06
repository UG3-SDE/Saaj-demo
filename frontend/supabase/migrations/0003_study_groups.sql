-- UKH Connect - Migration 0003: study groups, memberships, atomic join/leave, organizer controls
-- REQUIRES 0001 and 0002. Apply in the Supabase SQL Editor.

------------------------------------------------------------------
-- 1. Tables
------------------------------------------------------------------
create table public.study_groups (
  id uuid primary key default gen_random_uuid(),
  title text not null check (char_length(btrim(title)) between 1 and 120),
  topic text not null check (char_length(btrim(topic)) between 1 and 80),     -- course or subject
  description text not null default '' check (char_length(description) <= 2000),
  meeting_at timestamptz not null,
  location text not null check (char_length(btrim(location)) between 1 and 120),
  capacity int not null check (capacity between 2 and 100),
  organizer_id uuid not null references public.profiles (id) on delete cascade,
  club_id uuid references public.clubs (id) on delete restrict,               -- optional association
  status text not null default 'scheduled' check (status in ('scheduled', 'cancelled')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index study_groups_meeting_idx on public.study_groups (meeting_at);
create index study_groups_topic_idx on public.study_groups (topic);
create index study_groups_club_idx on public.study_groups (club_id);
create index study_groups_organizer_idx on public.study_groups (organizer_id);

create table public.study_group_members (
  group_id uuid not null references public.study_groups (id) on delete cascade,
  user_id uuid not null references public.profiles (id) on delete cascade,
  joined_at timestamptz not null default now(),
  primary key (group_id, user_id)
);
create index study_group_members_user_idx on public.study_group_members (user_id);

create trigger study_groups_touch before update on public.study_groups
  for each row execute function public.touch_updated_at();

------------------------------------------------------------------
-- 2. Helper functions (SECURITY DEFINER to avoid recursive RLS)
------------------------------------------------------------------
create function public.is_group_member(p_group uuid) returns boolean
language sql stable security definer set search_path = ''
as $$
  select exists (
    select 1 from public.study_group_members
    where group_id = p_group and user_id = auth.uid()
  )
$$;

create function public.is_group_organizer(p_group uuid) returns boolean
language sql stable security definer set search_path = ''
as $$
  select exists (
    select 1 from public.study_groups
    where id = p_group and organizer_id = auth.uid()
  )
$$;

------------------------------------------------------------------
-- 3. Stored RPC Functions (Atomic & Business-Critical Operations)
------------------------------------------------------------------

-- Discovery listing with aggregate counts, caller status, and club affiliation
create function public.list_study_groups()
returns table (
  id uuid,
  title text,
  topic text,
  description text,
  meeting_at timestamptz,
  location text,
  capacity int,
  organizer_id uuid,
  organizer_name text,
  club_id uuid,
  club_name text,
  status text,
  member_count bigint,
  is_member boolean,
  is_organizer boolean
)
language sql stable security definer set search_path = ''
as $$
  select
    g.id,
    g.title,
    g.topic,
    g.description,
    g.meeting_at,
    g.location,
    g.capacity,
    g.organizer_id,
    p.display_name as organizer_name,
    g.club_id,
    c.name as club_name,
    g.status,
    (select count(*) from public.study_group_members m where m.group_id = g.id) as member_count,
    exists (select 1 from public.study_group_members m where m.group_id = g.id and m.user_id = auth.uid()) as is_member,
    (g.organizer_id = auth.uid()) as is_organizer
  from public.study_groups g
  join public.profiles p on p.id = g.organizer_id
  left join public.clubs c on c.id = g.club_id
  where auth.uid() is not null
  order by g.meeting_at asc
$$;

-- Atomic Creation: Group and initial organizer membership succeed or fail together.
create function public.create_study_group(
  p_title text,
  p_topic text,
  p_description text,
  p_meeting_at timestamptz,
  p_location text,
  p_capacity int,
  p_club_id uuid default null
) returns uuid
language plpgsql security definer set search_path = ''
as $$
declare
  v_group_id uuid;
begin
  if auth.uid() is null then
    raise exception 'Please sign in first.';
  end if;

  if p_meeting_at <= now() then
    raise exception 'Meeting time must be in the future.';
  end if;

  if p_capacity < 2 or p_capacity > 100 then
    raise exception 'Capacity must be between 2 and 100 participants.';
  end if;

  -- Club-linked groups require current membership in that active club, or administrator privileges
  if p_club_id is not null then
    if not public.club_is_active(p_club_id) then
      raise exception 'The associated club is archived or does not exist.';
    end if;
    if not (public.is_admin() or public.is_club_member(p_club_id)) then
      raise exception 'You must be a member of the club to create a group linked to it.';
    end if;
  end if;

  insert into public.study_groups (
    title, topic, description, meeting_at, location, capacity, organizer_id, club_id
  ) values (
    p_title, p_topic, coalesce(p_description, ''), p_meeting_at, p_location, p_capacity, auth.uid(), p_club_id
  ) returning id into v_group_id;

  -- Creator automatically becomes a participant and counts toward capacity
  insert into public.study_group_members (group_id, user_id)
  values (v_group_id, auth.uid());

  return v_group_id;
end $$;

-- Atomic Join: Uses row locking (FOR UPDATE) to prevent race conditions when filling the final spot.
create function public.join_study_group(p_group uuid) returns void
language plpgsql security definer set search_path = ''
as $$
declare
  v_group record;
  v_count int;
begin
  if auth.uid() is null then
    raise exception 'Please sign in first.';
  end if;

  -- Lock group row to prevent concurrent joins from overfilling capacity
  select id, club_id, capacity, status, meeting_at
  into v_group
  from public.study_groups
  where id = p_group
  for update;

  if not found then
    raise exception 'Study group not found.';
  end if;

  if v_group.status = 'cancelled' then
    raise exception 'This study group has been cancelled.';
  end if;

  if v_group.meeting_at <= now() then
    raise exception 'This study group meeting has already passed.';
  end if;

  -- Eligibility: club-linked groups require active club membership
  if v_group.club_id is not null then
    if not (public.is_admin() or public.is_club_member(v_group.club_id)) then
      raise exception 'You must be a member of the associated club to join this study group.';
    end if;
  end if;

  if exists (select 1 from public.study_group_members where group_id = p_group and user_id = auth.uid()) then
    raise exception 'You are already a member of this study group.';
  end if;

  select count(*) into v_count from public.study_group_members where group_id = p_group;
  if v_count >= v_group.capacity then
    raise exception 'This study group is full.';
  end if;

  insert into public.study_group_members (group_id, user_id)
  values (p_group, auth.uid());
end $$;

-- Safe Leave: Organizers cannot leave their own group (must cancel instead).
create function public.leave_study_group(p_group uuid) returns void
language plpgsql security definer set search_path = ''
as $$
begin
  if auth.uid() is null then
    raise exception 'Please sign in first.';
  end if;

  if public.is_group_organizer(p_group) then
    raise exception 'Organizers cannot leave the group. You may cancel the group instead.';
  end if;

  delete from public.study_group_members
  where group_id = p_group and user_id = auth.uid();

  if not found then
    raise exception 'You are not a member of this study group.';
  end if;
end $$;

-- Organizer / Admin: Cancel Group
create function public.cancel_study_group(p_group uuid) returns void
language plpgsql security definer set search_path = ''
as $$
begin
  if auth.uid() is null then
    raise exception 'Please sign in first.';
  end if;

  if not (public.is_admin() or public.is_group_organizer(p_group)) then
    raise exception 'Only the organizer or an administrator can cancel this group.';
  end if;

  update public.study_groups
  set status = 'cancelled'
  where id = p_group;
end $$;

-- Organizer / Admin: Remove participant (cannot remove the organizer)
create function public.remove_study_group_member(p_group uuid, p_user uuid) returns void
language plpgsql security definer set search_path = ''
as $$
begin
  if auth.uid() is null then
    raise exception 'Please sign in first.';
  end if;

  if not (public.is_admin() or public.is_group_organizer(p_group)) then
    raise exception 'Only the organizer or an administrator can remove participants.';
  end if;

  if exists (select 1 from public.study_groups where id = p_group and organizer_id = p_user) then
    raise exception 'Cannot remove the group organizer.';
  end if;

  delete from public.study_group_members
  where group_id = p_group and user_id = p_user;

  if not found then
    raise exception 'Participant not found in this group.';
  end if;
end $$;

-- Organizer / Admin: Update Details (Capacity cannot be reduced below current participant count)
create function public.update_study_group_details(
  p_group uuid,
  p_title text,
  p_topic text,
  p_description text,
  p_meeting_at timestamptz,
  p_location text,
  p_capacity int
) returns void
language plpgsql security definer set search_path = ''
as $$
declare
  v_count int;
begin
  if auth.uid() is null then
    raise exception 'Please sign in first.';
  end if;

  if not (public.is_admin() or public.is_group_organizer(p_group)) then
    raise exception 'Only the organizer or an administrator can edit this group.';
  end if;

  select count(*) into v_count from public.study_group_members where group_id = p_group;
  if p_capacity < v_count then
    raise exception 'Capacity cannot be reduced below the current participant count (% members).', v_count;
  end if;

  if p_capacity > 100 then
    raise exception 'Capacity cannot exceed 100 participants.';
  end if;

  update public.study_groups
  set
    title = p_title,
    topic = p_topic,
    description = coalesce(p_description, ''),
    meeting_at = p_meeting_at,
    location = p_location,
    capacity = p_capacity
  where id = p_group;
end $$;

-- Grant execution to authenticated users
revoke all on function
  public.is_group_member(uuid),
  public.is_group_organizer(uuid),
  public.list_study_groups(),
  public.create_study_group(text, text, text, timestamptz, text, int, uuid),
  public.join_study_group(uuid),
  public.leave_study_group(uuid),
  public.cancel_study_group(uuid),
  public.remove_study_group_member(uuid, uuid),
  public.update_study_group_details(uuid, text, text, text, timestamptz, text, int)
  from public, anon;

grant execute on function
  public.is_group_member(uuid),
  public.is_group_organizer(uuid),
  public.list_study_groups(),
  public.create_study_group(text, text, text, timestamptz, text, int, uuid),
  public.join_study_group(uuid),
  public.leave_study_group(uuid),
  public.cancel_study_group(uuid),
  public.remove_study_group_member(uuid, uuid),
  public.update_study_group_details(uuid, text, text, text, timestamptz, text, int)
  to authenticated;

------------------------------------------------------------------
-- 4. Row Level Security
------------------------------------------------------------------
alter table public.study_groups enable row level security;
alter table public.study_group_members enable row level security;

-- Groups: Signed-in students can view group records (public metadata)
create policy "signed-in read study_groups"
  on public.study_groups for select to authenticated using (true);

-- Direct modifications are restricted: creations and cancellations go through RPCs
create policy "admin or organizer update study_groups"
  on public.study_groups for update to authenticated
  using (public.is_admin() or organizer_id = auth.uid())
  with check (public.is_admin() or organizer_id = auth.uid());

-- Participant Privacy: Full participant lists visible ONLY to group members, the organizer, and administrators
create policy "members and admins read participants"
  on public.study_group_members for select to authenticated
  using (
    user_id = auth.uid()
    or public.is_group_member(group_id)
    or public.is_group_organizer(group_id)
    or public.is_admin()
  );

-- No direct client INSERT/DELETE on study_group_members to ensure capacity & integrity cannot be bypassed
------------------------------------------------------------------
-- 5. Table Privileges
------------------------------------------------------------------
revoke all on public.study_groups, public.study_group_members from anon, authenticated;
grant select on public.study_groups, public.study_group_members to authenticated;

