-- UKH Connect - Migration 0002: clubs, memberships, leaders, announcements
-- REQUIRES 0001 to be applied first. Apply ONCE in the Supabase SQL Editor.
-- Rule of thumb used everywhere: the browser can READ what RLS allows, but every
-- sensitive WRITE (join, leave, remove member, assign leader) goes through a small,
-- validated database function. There are no direct INSERT/DELETE rights on memberships.

------------------------------------------------------------------
-- 1. Admins (manual bootstrap only; no client can write this table)
------------------------------------------------------------------
create table public.admins (
  user_id uuid primary key references auth.users (id) on delete cascade,
  created_at timestamptz not null default now()
);

------------------------------------------------------------------
-- 2. Tables
------------------------------------------------------------------
create table public.clubs (
  id uuid primary key default gen_random_uuid(),
  name text not null check (char_length(btrim(name)) between 1 and 80),
  category text not null check (char_length(btrim(category)) between 1 and 40),
  short_description text not null default '' check (char_length(short_description) <= 160),
  description text not null default '' check (char_length(description) <= 2000),
  archived_at timestamptz,                       -- archiving, never deleting
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create unique index clubs_name_unique on public.clubs (lower(name));
create index clubs_archived_idx on public.clubs (archived_at);

create table public.club_memberships (
  club_id uuid not null references public.clubs (id) on delete restrict,
  user_id uuid not null references public.profiles (id) on delete cascade,
  joined_at timestamptz not null default now(),
  primary key (club_id, user_id)                 -- prevents duplicate memberships
);
create index club_memberships_user_idx on public.club_memberships (user_id);

-- A leader MUST also be a member: the composite foreign key makes it impossible to
-- delete a leader's membership while they still lead (NO ACTION = checked at statement end).
create table public.club_leaders (
  club_id uuid not null,
  user_id uuid not null references public.profiles (id) on delete cascade,
  assigned_at timestamptz not null default now(),
  primary key (club_id, user_id),
  foreign key (club_id, user_id) references public.club_memberships (club_id, user_id)
);
create index club_leaders_user_idx on public.club_leaders (user_id);

create table public.club_announcements (
  id uuid primary key default gen_random_uuid(),
  club_id uuid not null references public.clubs (id) on delete restrict,
  author_id uuid not null default auth.uid() references public.profiles (id) on delete cascade,
  title text not null check (char_length(btrim(title)) between 1 and 120),
  body text not null check (char_length(btrim(body)) between 1 and 5000),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index club_announcements_club_idx on public.club_announcements (club_id, created_at desc);

create trigger clubs_touch before update on public.clubs
  for each row execute function public.touch_updated_at();
create trigger club_announcements_touch before update on public.club_announcements
  for each row execute function public.touch_updated_at();

------------------------------------------------------------------
-- 3. Helper functions used by RLS policies and RPCs.
--    SECURITY DEFINER so policies can check membership WITHOUT recursing into RLS.
--    Each one only answers a yes/no question about the CALLER (auth.uid()).
------------------------------------------------------------------
create function public.is_admin() returns boolean
language sql stable security definer set search_path = ''
as $$ select exists (select 1 from public.admins where user_id = auth.uid()) $$;

create function public.is_club_member(p_club uuid) returns boolean
language sql stable security definer set search_path = ''
as $$ select exists (select 1 from public.club_memberships
                     where club_id = p_club and user_id = auth.uid()) $$;

create function public.is_club_leader(p_club uuid) returns boolean
language sql stable security definer set search_path = ''
as $$ select exists (select 1 from public.club_leaders
                     where club_id = p_club and user_id = auth.uid()) $$;

create function public.club_is_active(p_club uuid) returns boolean
language sql stable security definer set search_path = ''
as $$ select exists (select 1 from public.clubs where id = p_club and archived_at is null) $$;

------------------------------------------------------------------
-- 4. RPC functions (the only way to change memberships / leadership).
--    All: validate auth.uid(), empty search_path, execute for signed-in users only.
--    User-facing problems use plain RAISE EXCEPTION messages the UI can show.
------------------------------------------------------------------
-- Directory data with member counts. Needed because raw membership rows are private,
-- yet everyone may see "how many members". Returns only counts and the caller's own status.
create function public.list_clubs()
returns table (id uuid, name text, category text, short_description text, description text,
               archived_at timestamptz, member_count bigint, is_member boolean, is_leader boolean)
language sql stable security definer set search_path = ''
as $$
  select c.id, c.name, c.category, c.short_description, c.description, c.archived_at,
         (select count(*) from public.club_memberships m where m.club_id = c.id),
         exists (select 1 from public.club_memberships m where m.club_id = c.id and m.user_id = auth.uid()),
         exists (select 1 from public.club_leaders l where l.club_id = c.id and l.user_id = auth.uid())
  from public.clubs c
  where auth.uid() is not null
    and (c.archived_at is null or public.is_admin() or public.is_club_member(c.id))
  order by c.name
$$;

create function public.join_club(p_club uuid) returns void
language plpgsql security definer set search_path = ''
as $$
begin
  if auth.uid() is null then raise exception 'Please sign in first.'; end if;
  if not public.club_is_active(p_club) then raise exception 'This club is archived or does not exist.'; end if;
  if public.is_club_member(p_club) then raise exception 'You are already a member of this club.'; end if;
  insert into public.club_memberships (club_id, user_id) values (p_club, auth.uid());
end $$;

create function public.leave_club(p_club uuid) returns void
language plpgsql security definer set search_path = ''
as $$
begin
  if auth.uid() is null then raise exception 'Please sign in first.'; end if;
  if public.is_club_leader(p_club) then
    raise exception 'Club leaders cannot leave. Ask an administrator to remove your leadership first.';
  end if;
  delete from public.club_memberships where club_id = p_club and user_id = auth.uid();
  if not found then raise exception 'You are not a member of this club.'; end if;
end $$;

-- Leaders manage membership of THEIR club only; they can never remove a leader.
create function public.remove_club_member(p_club uuid, p_user uuid) returns void
language plpgsql security definer set search_path = ''
as $$
begin
  if auth.uid() is null then raise exception 'Please sign in first.'; end if;
  if not (public.is_admin() or public.is_club_leader(p_club)) then
    raise exception 'You are not allowed to manage this club.';
  end if;
  if exists (select 1 from public.club_leaders where club_id = p_club and user_id = p_user) then
    raise exception 'A club leader cannot be removed as an ordinary member. An administrator must remove leadership first.';
  end if;
  delete from public.club_memberships where club_id = p_club and user_id = p_user;
  if not found then raise exception 'That person is not a member.'; end if;
end $$;

-- Leaders (and admins) edit descriptions only; name/category/archiving stay admin-only.
create function public.update_club_description(p_club uuid, p_short text, p_description text) returns void
language plpgsql security definer set search_path = ''
as $$
begin
  if auth.uid() is null then raise exception 'Please sign in first.'; end if;
  if not (public.is_admin() or public.is_club_leader(p_club)) then
    raise exception 'You are not allowed to edit this club.';
  end if;
  if char_length(coalesce(p_short, '')) > 160 or char_length(coalesce(p_description, '')) > 2000 then
    raise exception 'Description is too long.';
  end if;
  update public.clubs set short_description = coalesce(p_short, ''), description = coalesce(p_description, '')
   where id = p_club;
  if not found then raise exception 'Club not found.'; end if;
end $$;

-- Admin-only leadership assignment. Also makes the person a member (consistency rule).
create function public.assign_club_leader(p_club uuid, p_user uuid) returns void
language plpgsql security definer set search_path = ''
as $$
begin
  if auth.uid() is null then raise exception 'Please sign in first.'; end if;
  if not public.is_admin() then raise exception 'Only administrators can assign club leaders.'; end if;
  if not public.club_is_active(p_club) then raise exception 'This club is archived or does not exist.'; end if;
  insert into public.club_memberships (club_id, user_id) values (p_club, p_user) on conflict do nothing;
  insert into public.club_leaders (club_id, user_id) values (p_club, p_user) on conflict do nothing;
end $$;

create function public.remove_club_leader(p_club uuid, p_user uuid) returns void
language plpgsql security definer set search_path = ''
as $$
begin
  if auth.uid() is null then raise exception 'Please sign in first.'; end if;
  if not public.is_admin() then raise exception 'Only administrators can remove club leaders.'; end if;
  delete from public.club_leaders where club_id = p_club and user_id = p_user;
end $$;

-- Lock down execution: nobody by default, then only signed-in users.
revoke all on function
  public.is_admin(), public.is_club_member(uuid), public.is_club_leader(uuid), public.club_is_active(uuid),
  public.list_clubs(), public.join_club(uuid), public.leave_club(uuid),
  public.remove_club_member(uuid, uuid), public.update_club_description(uuid, text, text),
  public.assign_club_leader(uuid, uuid), public.remove_club_leader(uuid, uuid)
  from public, anon;
grant execute on function
  public.is_admin(), public.is_club_member(uuid), public.is_club_leader(uuid), public.club_is_active(uuid),
  public.list_clubs(), public.join_club(uuid), public.leave_club(uuid),
  public.remove_club_member(uuid, uuid), public.update_club_description(uuid, text, text),
  public.assign_club_leader(uuid, uuid), public.remove_club_leader(uuid, uuid)
  to authenticated;

------------------------------------------------------------------
-- 5. Profiles become readable by signed-in students (basic fields only; there is no
--    email or role column). Needed to show leader and member names.
------------------------------------------------------------------
drop policy "read own profile" on public.profiles;
create policy "signed-in read profiles" on public.profiles for select to authenticated using (true);

------------------------------------------------------------------
-- 6. Row Level Security
------------------------------------------------------------------
alter table public.admins enable row level security;
alter table public.clubs enable row level security;
alter table public.club_memberships enable row level security;
alter table public.club_leaders enable row level security;
alter table public.club_announcements enable row level security;

-- admins: admins can see the list. Nobody can write through the API.
create policy "admins read admins" on public.admins for select to authenticated using (public.is_admin());

-- clubs: archived clubs are visible only to admins and existing members (history).
create policy "read visible clubs" on public.clubs for select to authenticated
  using (archived_at is null or public.is_admin() or public.is_club_member(id));
create policy "admin insert clubs" on public.clubs for insert to authenticated
  with check (public.is_admin());
create policy "admin update clubs" on public.clubs for update to authenticated
  using (public.is_admin()) with check (public.is_admin());
-- no delete policy: clubs are archived, never deleted.

-- memberships: you see your own rows; a leader sees their club's members; admins see all.
-- No INSERT/UPDATE/DELETE policies: changes happen only through the RPC functions above.
create policy "read relevant memberships" on public.club_memberships for select to authenticated
  using (user_id = auth.uid() or public.is_club_leader(club_id) or public.is_admin());

-- leaders: public to signed-in users (shown on the club page). Writes only via admin RPCs.
create policy "read leaders" on public.club_leaders for select to authenticated using (true);

-- announcements: members, leaders (who are members) and admins read.
-- Only a leader of THAT club (or an admin) may write, and never in an archived club.
create policy "read announcements" on public.club_announcements for select to authenticated
  using (public.is_club_member(club_id) or public.is_club_leader(club_id) or public.is_admin());
create policy "leaders insert announcements" on public.club_announcements for insert to authenticated
  with check ((public.is_club_leader(club_id) or public.is_admin())
              and public.club_is_active(club_id)
              and author_id = auth.uid());
create policy "leaders update announcements" on public.club_announcements for update to authenticated
  using (public.is_club_leader(club_id) or public.is_admin())
  with check (public.is_club_leader(club_id) or public.is_admin());
create policy "leaders delete announcements" on public.club_announcements for delete to authenticated
  using (public.is_club_leader(club_id) or public.is_admin());

------------------------------------------------------------------
-- 7. Table privileges (defence in depth). Supabase grants broad defaults, so revoke first.
------------------------------------------------------------------
revoke all on public.admins, public.clubs, public.club_memberships,
              public.club_leaders, public.club_announcements from anon, authenticated;

grant select on public.admins, public.club_memberships, public.club_leaders to authenticated;
grant select on public.clubs to authenticated;
grant insert (name, category, short_description, description) on public.clubs to authenticated;
grant update (name, category, short_description, description, archived_at) on public.clubs to authenticated;
grant select on public.club_announcements to authenticated;
-- author_id is NOT insertable: it always defaults to the signed-in user.
grant insert (club_id, title, body) on public.club_announcements to authenticated;
-- club_id and author_id can never be changed after posting.
grant update (title, body) on public.club_announcements to authenticated;
grant delete on public.club_announcements to authenticated;

