-- UKH Connect - Migration 0005: Phase 1 Functional Scope Alignment
-- REQUIRES 0001, 0002, 0003, and 0004 to be applied first.
-- Safe to apply on both a clean installation and an existing development database.
-- Scope:
--   1. US-02: Student profile courses & interests tables, RLS, grants, and atomic update RPC.
--   2. US-03: Active-only club discovery RPC and category index.
--   3. US-11 (Deferred): Restrict club-leader access to full club membership rosters and member removal.

------------------------------------------------------------------
-- 1. Student Profile Courses & Interests (US-02)
--    Implementation limits:
--      - Course name: 1..80 trimmed characters, max 20 courses per profile.
--      - Interest name: 1..60 trimmed characters, max 20 interests per profile.
--      - Case-insensitive uniqueness per student profile.
------------------------------------------------------------------
create table if not exists public.profile_courses (
  id uuid primary key default gen_random_uuid(),
  profile_id uuid not null references public.profiles (id) on delete cascade,
  course_name text not null check (
    char_length(btrim(course_name)) between 1 and 80
    and course_name = btrim(course_name)
  ),
  position smallint not null default 0 check (position between 0 and 99),
  created_at timestamptz not null default now()
);

create unique index if not exists profile_courses_profile_lower_idx
  on public.profile_courses (profile_id, lower(course_name));

create index if not exists profile_courses_profile_pos_idx
  on public.profile_courses (profile_id, position);

create table if not exists public.profile_interests (
  id uuid primary key default gen_random_uuid(),
  profile_id uuid not null references public.profiles (id) on delete cascade,
  interest_name text not null check (
    char_length(btrim(interest_name)) between 1 and 60
    and interest_name = btrim(interest_name)
  ),
  position smallint not null default 0 check (position between 0 and 99),
  created_at timestamptz not null default now()
);

create unique index if not exists profile_interests_profile_lower_idx
  on public.profile_interests (profile_id, lower(interest_name));

create index if not exists profile_interests_profile_pos_idx
  on public.profile_interests (profile_id, position);

-- Enforce maximum 20 entries per student even on direct table inserts
create or replace function public.enforce_profile_list_limit() returns trigger
language plpgsql security definer set search_path = ''
as $$
declare
  v_count int;
begin
  if tg_table_name = 'profile_courses' then
    select count(*) into v_count
    from public.profile_courses
    where profile_id = new.profile_id;
    if v_count >= 20 then
      raise exception 'You can add at most 20 courses.';
    end if;
  elsif tg_table_name = 'profile_interests' then
    select count(*) into v_count
    from public.profile_interests
    where profile_id = new.profile_id;
    if v_count >= 20 then
      raise exception 'You can add at most 20 interests.';
    end if;
  end if;
  return new;
end $$;

revoke all on function public.enforce_profile_list_limit() from public, anon, authenticated;

drop trigger if exists profile_courses_limit_trg on public.profile_courses;
create trigger profile_courses_limit_trg
  before insert on public.profile_courses
  for each row execute function public.enforce_profile_list_limit();

drop trigger if exists profile_interests_limit_trg on public.profile_interests;
create trigger profile_interests_limit_trg
  before insert on public.profile_interests
  for each row execute function public.enforce_profile_list_limit();

------------------------------------------------------------------
-- 2. RLS & Least-Privilege Grants for Courses and Interests (US-02, NFR-06, NFR-07)
------------------------------------------------------------------
alter table public.profile_courses enable row level security;
alter table public.profile_interests enable row level security;

drop policy if exists "signed-in read profile courses" on public.profile_courses;
create policy "signed-in read profile courses"
  on public.profile_courses for select to authenticated
  using (true);

drop policy if exists "insert own profile courses" on public.profile_courses;
create policy "insert own profile courses"
  on public.profile_courses for insert to authenticated
  with check (profile_id = auth.uid());

drop policy if exists "update own profile courses" on public.profile_courses;
create policy "update own profile courses"
  on public.profile_courses for update to authenticated
  using (profile_id = auth.uid())
  with check (profile_id = auth.uid());

drop policy if exists "delete own profile courses" on public.profile_courses;
create policy "delete own profile courses"
  on public.profile_courses for delete to authenticated
  using (profile_id = auth.uid());

drop policy if exists "signed-in read profile interests" on public.profile_interests;
create policy "signed-in read profile interests"
  on public.profile_interests for select to authenticated
  using (true);

drop policy if exists "insert own profile interests" on public.profile_interests;
create policy "insert own profile interests"
  on public.profile_interests for insert to authenticated
  with check (profile_id = auth.uid());

drop policy if exists "update own profile interests" on public.profile_interests;
create policy "update own profile interests"
  on public.profile_interests for update to authenticated
  using (profile_id = auth.uid())
  with check (profile_id = auth.uid());

drop policy if exists "delete own profile interests" on public.profile_interests;
create policy "delete own profile interests"
  on public.profile_interests for delete to authenticated
  using (profile_id = auth.uid());

revoke all on public.profile_courses, public.profile_interests from public, anon, authenticated;
grant select on public.profile_courses, public.profile_interests to authenticated;
grant insert (profile_id, course_name, position), update (course_name, position), delete
  on public.profile_courses to authenticated;
grant insert (profile_id, interest_name, position), update (interest_name, position), delete
  on public.profile_interests to authenticated;

------------------------------------------------------------------
-- 3. Atomic Transactional Profile Update RPC (US-02 AC1, AC3)
--    Updates basic profile fields, courses, and interests in a single transaction.
--    Always operates strictly on auth.uid(); any validation error rolls back all changes.
------------------------------------------------------------------
create or replace function public.update_my_profile(
  p_display_name text,
  p_department_id int default null,
  p_year_of_study smallint default null,
  p_courses text[] default array[]::text[],
  p_interests text[] default array[]::text[]
) returns void
language plpgsql security definer set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_display_name text;
  v_courses text[] := coalesce(p_courses, array[]::text[]);
  v_interests text[] := coalesce(p_interests, array[]::text[]);
  v_norm text;
  v_seen_courses text[] := array[]::text[];
  v_seen_interests text[] := array[]::text[];
  v_idx int;
begin
  if v_uid is null then
    raise exception 'Please sign in first.';
  end if;

  v_display_name := regexp_replace(btrim(coalesce(p_display_name, '')), '\s+', ' ', 'g');
  if char_length(v_display_name) < 1 or char_length(v_display_name) > 60 then
    raise exception 'Display name must be between 1 and 60 characters.';
  end if;

  if p_year_of_study is not null and (p_year_of_study < 1 or p_year_of_study > 7) then
    raise exception 'Year of study must be between 1 and 7.';
  end if;

  if p_department_id is not null and not exists (
    select 1 from public.departments d where d.id = p_department_id
  ) then
    raise exception 'Selected department does not exist.';
  end if;

  if cardinality(v_courses) > 20 then
    raise exception 'You can add at most 20 courses.';
  end if;

  if cardinality(v_interests) > 20 then
    raise exception 'You can add at most 20 interests.';
  end if;

  -- Validate courses before mutating
  for v_idx in 1..coalesce(cardinality(v_courses), 0) loop
    v_norm := regexp_replace(btrim(coalesce(v_courses[v_idx], '')), '\s+', ' ', 'g');
    if char_length(v_norm) < 1 or char_length(v_norm) > 80 then
      raise exception 'Each course must be between 1 and 80 characters.';
    end if;
    if lower(v_norm) = any(v_seen_courses) then
      raise exception 'Duplicate courses are not allowed.';
    end if;
    v_seen_courses := array_append(v_seen_courses, lower(v_norm));
    v_courses[v_idx] := v_norm;
  end loop;

  -- Validate interests before mutating
  for v_idx in 1..coalesce(cardinality(v_interests), 0) loop
    v_norm := regexp_replace(btrim(coalesce(v_interests[v_idx], '')), '\s+', ' ', 'g');
    if char_length(v_norm) < 1 or char_length(v_norm) > 60 then
      raise exception 'Each interest must be between 1 and 60 characters.';
    end if;
    if lower(v_norm) = any(v_seen_interests) then
      raise exception 'Duplicate interests are not allowed.';
    end if;
    v_seen_interests := array_append(v_seen_interests, lower(v_norm));
    v_interests[v_idx] := v_norm;
  end loop;

  update public.profiles
  set display_name = v_display_name,
      department_id = p_department_id,
      year_of_study = p_year_of_study
  where id = v_uid;

  if not found then
    raise exception 'Profile not found for current user.';
  end if;

  delete from public.profile_courses where profile_id = v_uid;
  for v_idx in 1..coalesce(cardinality(v_courses), 0) loop
    insert into public.profile_courses (profile_id, course_name, position)
    values (v_uid, v_courses[v_idx], v_idx - 1);
  end loop;

  delete from public.profile_interests where profile_id = v_uid;
  for v_idx in 1..coalesce(cardinality(v_interests), 0) loop
    insert into public.profile_interests (profile_id, interest_name, position)
    values (v_uid, v_interests[v_idx], v_idx - 1);
  end loop;
end $$;

revoke all on function public.update_my_profile(text, int, smallint, text[], text[]) from public, anon;
grant execute on function public.update_my_profile(text, int, smallint, text[], text[]) to authenticated;

------------------------------------------------------------------
-- 4. Dedicated Active-Club Discovery RPC & Index (US-03 AC1, AC2)
--    Excludes archived clubs unconditionally for normal club discovery,
--    preserving public.list_clubs() for Admin, My Clubs, and historical views.
------------------------------------------------------------------
create index if not exists clubs_active_category_idx
  on public.clubs (category)
  where archived_at is null;

create or replace function public.list_active_clubs()
returns table (
  id uuid,
  name text,
  category text,
  short_description text,
  description text,
  archived_at timestamptz,
  member_count bigint,
  is_member boolean,
  is_leader boolean
)
language sql stable security definer set search_path = ''
as $$
  select
    c.id,
    c.name,
    c.category,
    c.short_description,
    c.description,
    c.archived_at,
    (select count(*) from public.club_memberships m where m.club_id = c.id),
    exists (
      select 1 from public.club_memberships m
      where m.club_id = c.id and m.user_id = auth.uid()
    ),
    exists (
      select 1 from public.club_leaders l
      where l.club_id = c.id and l.user_id = auth.uid()
    )
  from public.clubs c
  where auth.uid() is not null
    and c.archived_at is null
  order by c.name
$$;

revoke all on function public.list_active_clubs() from public, anon;
grant execute on function public.list_active_clubs() to authenticated;

------------------------------------------------------------------
-- 5. Restrict Deferred Club Leader Member Roster & Removal (US-11 Cut)
--    - Ordinary club leaders may no longer read full club_memberships rosters.
--    - Ordinary club leaders may no longer call remove_club_member.
--    - Administrator oversight and ordinary student self-join/self-leave (US-04) remain intact.
------------------------------------------------------------------
drop policy if exists "read relevant memberships" on public.club_memberships;
create policy "read relevant memberships"
  on public.club_memberships for select to authenticated
  using (user_id = auth.uid() or public.is_admin());

create or replace function public.remove_club_member(p_club uuid, p_user uuid) returns void
language plpgsql security definer set search_path = ''
as $$
begin
  if auth.uid() is null then
    raise exception 'Please sign in first.';
  end if;
  if not public.is_admin() then
    raise exception 'Club member removal is not available to club leaders.';
  end if;
  if exists (
    select 1 from public.club_leaders
    where club_id = p_club and user_id = p_user
  ) then
    raise exception 'A club leader cannot be removed as an ordinary member. Remove leadership first.';
  end if;
  delete from public.club_memberships
  where club_id = p_club and user_id = p_user;
  if not found then
    raise exception 'That person is not a member.';
  end if;
end $$;

revoke all on function public.remove_club_member(uuid, uuid) from public, anon;
grant execute on function public.remove_club_member(uuid, uuid) to authenticated;
