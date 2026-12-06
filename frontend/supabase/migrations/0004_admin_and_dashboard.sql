-- UKH Connect - Migration 0004: Admin counts & Student dashboard feeds
-- REQUIRES 0001, 0002, 0003. Apply in the Supabase SQL Editor.

------------------------------------------------------------------
-- 1. Admin aggregate counts (real SQL counts, no fake analytics)
------------------------------------------------------------------
create function public.get_system_counts()
returns table (
  total_students bigint,
  active_clubs bigint,
  archived_clubs bigint,
  scheduled_study_groups bigint,
  total_announcements bigint
)
language sql stable security definer set search_path = ''
as $$
  select
    (select count(*) from public.profiles),
    (select count(*) from public.clubs where archived_at is null),
    (select count(*) from public.clubs where archived_at is not null),
    (select count(*) from public.study_groups where status = 'scheduled' and meeting_at > now()),
    (select count(*) from public.club_announcements)
  where public.is_admin();
$$;

revoke all on function public.get_system_counts() from public, anon;
grant execute on function public.get_system_counts() to authenticated;

------------------------------------------------------------------
-- 2. Student dashboard unified announcements feed
--    Returns recent announcements strictly from clubs the student has joined
------------------------------------------------------------------
create function public.get_dashboard_announcements(p_limit int default 5)
returns table (
  id uuid,
  club_id uuid,
  club_name text,
  author_id uuid,
  author_name text,
  title text,
  body text,
  created_at timestamptz
)
language sql stable security definer set search_path = ''
as $$
  select
    a.id,
    a.club_id,
    c.name as club_name,
    a.author_id,
    p.display_name as author_name,
    a.title,
    a.body,
    a.created_at
  from public.club_announcements a
  join public.clubs c on c.id = a.club_id
  join public.profiles p on p.id = a.author_id
  where auth.uid() is not null
    and public.is_club_member(a.club_id)
  order by a.created_at desc
  limit coalesce(p_limit, 5);
$$;

revoke all on function public.get_dashboard_announcements(int) from public, anon;
grant execute on function public.get_dashboard_announcements(int) to authenticated;

------------------------------------------------------------------
-- 3. Admin Club Management RPCs
------------------------------------------------------------------
create function public.admin_create_club(
  p_name text,
  p_category text,
  p_short_description text,
  p_description text
) returns uuid
language plpgsql security definer set search_path = ''
as $$
declare
  v_id uuid;
begin
  if auth.uid() is null or not public.is_admin() then
    raise exception 'Administrator privileges required.';
  end if;

  insert into public.clubs (name, category, short_description, description)
  values (p_name, p_category, coalesce(p_short_description, ''), coalesce(p_description, ''))
  returning id into v_id;

  return v_id;
end $$;

create function public.admin_set_club_archived(p_club uuid, p_archived boolean) returns void
language plpgsql security definer set search_path = ''
as $$
begin
  if auth.uid() is null or not public.is_admin() then
    raise exception 'Administrator privileges required.';
  end if;

  update public.clubs
  set archived_at = case when p_archived then now() else null end
  where id = p_club;

  if not found then
    raise exception 'Club not found.';
  end if;
end $$;

revoke all on function public.admin_create_club(text, text, text, text), public.admin_set_club_archived(uuid, boolean) from public, anon;
grant execute on function public.admin_create_club(text, text, text, text), public.admin_set_club_archived(uuid, boolean) to authenticated;

