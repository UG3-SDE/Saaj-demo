-- DEVELOPMENT ONLY: Sample study groups with relative dates.
-- Safe to run in Supabase SQL editor after migrations 0001, 0002, 0003 and dev_clubs.sql.
do $$
declare
  v_user uuid;
  v_movie_club uuid;
  v_eng_club uuid;
  v_g1 uuid;
  v_g2 uuid;
  v_g3 uuid;
  v_g4 uuid;
  v_g5 uuid;
begin
  -- Use any existing student profile as organizer for demo data
  select id into v_user from public.profiles limit 1;
  if v_user is null then
    raise notice 'No user profile found. Please register at least one student user before running dev_study_groups.sql.';
    return;
  end if;

  select id into v_movie_club from public.clubs where name = 'Demo Movie Club';
  select id into v_eng_club from public.clubs where name = 'Demo Engineering Club';

  -- 1. Upcoming independent group (Available)
  insert into public.study_groups (title, topic, description, meeting_at, location, capacity, organizer_id, status)
  values (
    'Calculus I Midterm Review',
    'Calculus I',
    'Reviewing derivatives and integration for the upcoming exam.',
    now() + interval '3 days',
    'Library Room 204',
    5,
    v_user,
    'scheduled'
  ) returning id into v_g1;
  insert into public.study_group_members (group_id, user_id) values (v_g1, v_user) on conflict do nothing;

  -- 2. Upcoming club-linked group (Associated with Engineering club)
  if v_eng_club is not null then
    insert into public.study_groups (title, topic, description, meeting_at, location, capacity, organizer_id, club_id, status)
    values (
      'Robotics Project Hack Session',
      'Intro to Programming',
      'Hands-on session building Arduino circuits and basic sensors.',
      now() + interval '5 days',
      'Engineering Lab B',
      8,
      v_user,
      v_eng_club,
      'scheduled'
    ) returning id into v_g2;
    insert into public.study_group_members (group_id, user_id) values (v_g2, v_user) on conflict do nothing;
  end if;

  -- 3. Full group (Capacity reached)
  insert into public.study_groups (title, topic, description, meeting_at, location, capacity, organizer_id, status)
  values (
    'Anatomy Flashcard Sprint',
    'Anatomy',
    'Intensive session memorizing skeletal and muscular anatomy.',
    now() + interval '2 days',
    'Student Center Table 4',
    2,
    v_user,
    'scheduled'
  ) returning id into v_g3;
  insert into public.study_group_members (group_id, user_id) values (v_g3, v_user) on conflict do nothing;

  -- 4. Cancelled group
  insert into public.study_groups (title, topic, description, meeting_at, location, capacity, organizer_id, status)
  values (
    'Physics I Problem Set Workshop',
    'Physics I',
    'Cancelled due to room unavailability.',
    now() + interval '4 days',
    'Online (Google Meet)',
    6,
    v_user,
    'cancelled'
  ) returning id into v_g4;
  insert into public.study_group_members (group_id, user_id) values (v_g4, v_user) on conflict do nothing;

  -- 5. Past group
  insert into public.study_groups (title, topic, description, meeting_at, location, capacity, organizer_id, status)
  values (
    'Intro to Python Basics',
    'Intro to Programming',
    'Completed orientation to syntax and data types.',
    now() - interval '2 days',
    'Lab 101',
    10,
    v_user,
    'scheduled'
  ) returning id into v_g5;
  insert into public.study_group_members (group_id, user_id) values (v_g5, v_user) on conflict do nothing;

  raise notice 'Sample study groups created successfully.';
end $$;

