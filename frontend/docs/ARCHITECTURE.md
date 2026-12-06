# Architecture

## 1. System Overview
- **Frontend (`src/`)**: React 19, TypeScript, Vite 8, Tailwind CSS v4, React Router v7, and Framer Motion.
  - **Public Experience (`src/campus/`, `PublicExperienceShell.tsx`)**: Unified photorealistic UKH campus renderer (`PhotoDepthRenderer.ts`, `DescentSurface.ts`, `director.ts`) with spatial glass navigation and authentication sheets (`/`, `/login`, `/register`, `/forgot-password`, `/update-password`, `/about`).
  - **Authenticated Portal (`Layout.tsx`, `CampusNav.tsx`, `src/pages/`)**: Code-split student, club-leader, and administrator views backed by domain modules in `src/lib/`.
- **Backend (`supabase/migrations/`)**: Hosted PostgreSQL + Supabase Auth. The browser uses only the public publishable key (`VITE_SUPABASE_PUBLISHABLE_KEY`). All authorization is enforced server-side via PostgreSQL Row Level Security (RLS), column-level privileges, and `SECURITY DEFINER` RPCs with `search_path = ''`.
- **Time (`src/lib/time.ts`)**: Stored as `timestamptz` in UTC and formatted consistently in `Asia/Baghdad` via `Intl.DateTimeFormat`.

## 2. Student Profile Data Model (`US-02` — Migrations `0001` & `0005`)
- **`public.profiles`**: One row per `auth.users` account (created automatically by an `AFTER INSERT` trigger on `auth.users`). Stores only student-visible fields: `id`, `display_name`, `department_id`, `year_of_study`, `created_at`, `updated_at`. **No `email` and no `role` column exist in `public.profiles`.**
- **`public.profile_courses` & `public.profile_interests`** (added in `0005_phase1_scope_alignment.sql`):
  - Normalized child tables linked to `public.profiles(id) ON DELETE CASCADE` with explicit `position` ordering.
  - Case-insensitive per-student uniqueness enforced by unique indexes on `(profile_id, lower(course_name))` and `(profile_id, lower(interest_name))`.
  - **Documented implementation limits** (chosen as practical safeguards since no official UKH course catalogue is connected):
    - Display name: `1–60` trimmed characters (whitespace collapsed).
    - Course entry: `1–80` trimmed characters, maximum **20** courses per student (enforced in Zod, `update_my_profile`, and the `profile_courses_limit_trg` trigger).
    - Interest entry: `1–60` trimmed characters, maximum **20** interests per student (enforced in Zod, `update_my_profile`, and the `profile_interests_limit_trg` trigger).
- **Atomic Updates (`public.update_my_profile`)**:
  - Validates and updates `profiles`, `profile_courses`, and `profile_interests` inside a single PostgreSQL transaction scoped strictly to `auth.uid()`. Any validation or constraint failure rolls back the entire save so partial updates cannot occur.
- **Single-Query Reads (`fetchProfile` in `src/lib/profile.ts`)**:
  - Fetches `profiles` together with `departments(name)`, `profile_courses`, and `profile_interests` in one relational PostgREST request to minimize latency toward the 2-second response target (`NFR-01`).
- **Routes**:
  - `/account` — Owner's account overview (includes private Auth email visible only to the signed-in owner + **Edit profile** action).
  - `/account/edit` — Controlled profile & keyboard-accessible tag editor.
  - `/profiles/:id` — Protected read-only student profile view for signed-in peers (never renders private email or edit controls for other students).

## 3. Clubs & Membership Architecture (`US-03`–`US-06`, `US-11` Deferred)
- **Active Discovery vs Historical Views**:
  - `public.list_active_clubs()` (`0005`) returns strictly active clubs (`archived_at IS NULL`) for normal student discovery (`/clubs`), guaranteeing archived clubs never appear in discovery results (`US-03 AC2`).
  - `public.list_clubs()` (`0002`) continues to return archived clubs to administrators (`AdminDashboard`) and existing historical members (`MyClubs`, `ClubDetail`).
- **Deferred `US-11` Enforcement**:
  - Per the corrected project scope, ordinary club-member roster management and leader-initiated member removal are excluded from the MVP.
  - Migration `0005` restricts `club_memberships` `SELECT` RLS to `(user_id = auth.uid() or public.is_admin())` and restricts `public.remove_club_member` to administrators only.
