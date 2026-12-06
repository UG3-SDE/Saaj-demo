-- DEVELOPMENT ONLY: four sample clubs aligned with official UKH Connect demonstration categories
-- (Movie, Engineering, Sports, Medical). Clearly labelled as demo data; contains zero student records.
-- Run in the Supabase SQL Editor after 0002. Safe to run multiple times without duplicating clubs
-- or overwriting descriptions edited by assigned club leaders.

-- 1. Align existing untouched demo club categories if seeded with earlier placeholder categories
update public.clubs
set category = case lower(name)
  when 'demo movie club' then 'Movie'
  when 'demo engineering club' then 'Engineering'
  when 'demo sports club' then 'Sports'
  when 'demo medical club' then 'Medical'
  else category
end
where lower(name) in (
  'demo movie club',
  'demo engineering club',
  'demo sports club',
  'demo medical club'
)
and category in ('Arts', 'Academic');

-- 2. Insert any missing demonstration clubs
insert into public.clubs (name, category, short_description, description)
select v.name, v.category, v.short_description, v.description
from (values
  ('Demo Movie Club',       'Movie',       'Demo club: film screenings, cinematography, and discussion.', 'DEMO DATA. A sample campus club for film appreciation and student screenings.'),
  ('Demo Engineering Club', 'Engineering', 'Demo club: robotics, hardware builds, and peer workshops.',   'DEMO DATA. A sample campus club for collaborative engineering projects.'),
  ('Demo Sports Club',      'Sports',      'Demo club: friendly campus matches and fitness sessions.',    'DEMO DATA. A sample campus club for student sports and recreation.'),
  ('Demo Medical Club',     'Medical',     'Demo club: clinical study circles and health awareness.',     'DEMO DATA. A sample campus club for medical and health-sciences students.')
) as v(name, category, short_description, description)
where not exists (
  select 1 from public.clubs c where lower(c.name) = lower(v.name)
);
