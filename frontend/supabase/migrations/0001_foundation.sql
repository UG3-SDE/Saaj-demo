-- UKH Connect - Migration 0001: accounts + profiles (milestone 1)
-- Apply ONCE in the Supabase SQL Editor of the hosted project.
-- Scope: departments list, profiles, automatic profile creation, RLS.
-- Interests, courses, clubs, admins etc. come in LATER migrations.

------------------------------------------------------------------
-- 1. Departments (config list). Rows are DEMONSTRATION DATA, not official UKH data.
------------------------------------------------------------------
create table public.departments (
  id serial primary key,
  name text not null unique check (char_length(name) between 1 and 80),
  is_demo boolean not null default true
);

insert into public.departments (name) values
  ('Demo: Engineering'),
  ('Demo: Medicine'),
  ('Demo: Business'),
  ('Demo: Computer Science');

------------------------------------------------------------------
-- 2. Profiles. One row per auth user. No email, no role/admin column.
--    (Passwords and emails live only in Supabase Auth.)
------------------------------------------------------------------
create table public.profiles (
  id uuid primary key references auth.users (id) on delete cascade,
  display_name text not null check (char_length(btrim(display_name)) between 1 and 60),
  department_id int references public.departments (id) on delete set null,
  year_of_study smallint check (year_of_study between 1 and 7),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

------------------------------------------------------------------
-- 3. Triggers
------------------------------------------------------------------
-- Keep updated_at honest (client cannot set it: no UPDATE grant on that column).
create function public.touch_updated_at() returns trigger
language plpgsql set search_path = ''
as $$ begin new.updated_at = now(); return new; end $$;

create trigger profiles_touch before update on public.profiles
  for each row execute function public.touch_updated_at();

-- Create the profile row automatically when someone registers.
-- SECURITY DEFINER is needed because the new user has no INSERT right on profiles
-- (we deliberately give none). It only inserts the new user's own id, and its
-- search_path is empty so it cannot be hijacked.
create function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = ''
as $$
declare n text;
begin
  n := left(btrim(coalesce(new.raw_user_meta_data ->> 'display_name', '')), 60);
  if n = '' then n := 'Student'; end if;
  insert into public.profiles (id, display_name) values (new.id, n);
  return new;
end $$;

-- Nobody can call it directly; only the trigger runs it.
revoke all on function public.handle_new_user() from public, anon, authenticated;

create trigger on_auth_user_created after insert on auth.users
  for each row execute function public.handle_new_user();

------------------------------------------------------------------
-- 4. Row Level Security
------------------------------------------------------------------
alter table public.departments enable row level security;
alter table public.profiles enable row level security;

-- Departments: any signed-in user may read. No write policy => nobody can
-- change the list through the API (edit it in the SQL editor).
create policy "signed-in read departments"
  on public.departments for select to authenticated using (true);

-- Profiles: you can see ONLY your own row for now (least privilege;
-- reading other students' basic profiles is added with the clubs/groups features).
create policy "read own profile"
  on public.profiles for select to authenticated
  using (id = auth.uid());

-- You can update ONLY your own row, and cannot move it to another id.
create policy "update own profile"
  on public.profiles for update to authenticated
  using (id = auth.uid())
  with check (id = auth.uid());

-- No INSERT policy (the trigger creates rows) and no DELETE policy
-- (rows disappear only if the auth account is deleted, via cascade).

------------------------------------------------------------------
-- 5. Table privileges (defence in depth on top of RLS)
------------------------------------------------------------------
revoke all on public.departments, public.profiles from anon, authenticated;
grant select on public.departments to authenticated;
grant select on public.profiles to authenticated;
-- Column-level: only these three fields are editable by the client.
grant update (display_name, department_id, year_of_study) on public.profiles to authenticated;
