# UKH Connect

A student community and peer-learning web application prototype built for the **University of Kurdistan Hewlêr (UKH)** semester project.

> [!NOTE]
> **Disclaimer**: UKH Connect is an educational student prototype. It is not an official service of the University of Kurdistan Hewlêr, is not endorsed by university administration, and does not replace official university email or Moodle.

---

## Features

1. **Authentication & Student Profiles (`US-01`, `US-02`)**:
   - Email/password registration, login, session persistence across page refreshes, and password reset.
   - Student profile management: display name, department, academic year, courses, and interests (saved atomically via `update_my_profile`).
   - Protected peer student profile views (`/profiles/:id`) accessible from club leadership, announcement authors, and authorized study-group views.
   - Privacy by design (`NFR-07`): student email addresses are strictly private to the account owner on `/account` and are never stored in or returned from `public.profiles`.
2. **Clubs & Communities (`US-03`, `US-04`, `US-05`, `US-06`)**:
   - Active-only club discovery directory (`/clubs`) with live case-insensitive search by name or category, category filtering (*Movie*, *Engineering*, *Sports*, *Medical*, plus admin-created categories), and one-click **Reset filters**.
   - Club detail pages showing active membership counts and assigned club leaders.
   - One-click join/leave with database constraints preventing duplicate joins, archived-club joins, and orphaned club leaders.
   - Member-scoped club announcements and scoped club-leader controls (edit club descriptions and publish/edit/delete announcements).
   - *Note (`US-11` Deferred)*: Ordinary club-member roster viewing and removal by club leaders are excluded from the MVP per the corrected project backlog.
3. **Course-Based Study Groups (`US-07`–`US-10`)**:
   - Peer study groups (both independent and club-linked).
   - Discovery directory with filters: topic, club association, availability, and tabs (*Upcoming*, *Past Sessions*, *Cancelled*).
   - Atomic concurrency protection (`FOR UPDATE` row locking) preventing overbooked sessions.
   - Meeting dates consistently formatted and labelled in **Asia/Baghdad** time.
   - Participant list privacy (attendee names visible only to joined members and organizers) and organizer participant-removal controls (`US-10`).
4. **Dashboards (`US-12`, `US-13`)**:
   - **Student Dashboard**: Welcome banner, quick actions, recent announcements feed from joined clubs, and upcoming study sessions.
   - **Leader Dashboard**: Workspace for students assigned to lead campus clubs.
   - **Administrator Console**: Real database counts, club creation, archiving/restoration, and leader assignment.

---

## Technology Stack

- **Frontend**: React 19, TypeScript, Vite, Tailwind CSS v4, React Router v7, Framer Motion, WebGL photographic campus stage.
- **Backend**: Supabase (PostgreSQL 15+, Supabase Auth, Row Level Security, `SECURITY DEFINER` RPCs).
- **Validation**: Shared Zod schemas + PostgreSQL `CHECK` constraints, unique indexes, and triggers.
- **Testing**: Vitest, React Testing Library, and live Supabase RLS/RPC integration suites.

---

## Getting Started

### 1. Prerequisites
- Node.js LTS (v20+ or v22+)
- A hosted or local Supabase project

### 2. Local Setup
```bash
git clone https://github.com/AlandSeerwan/loxoshi.git
cd loxoshi
npm install
cp .env.example .env.local
```
Populate `VITE_SUPABASE_URL` and `VITE_SUPABASE_PUBLISHABLE_KEY` in `.env.local`.

### 3. Database Migrations (Run in Order in Supabase SQL Editor)
Execute the SQL files in order in your Supabase project's **SQL Editor**:
1. `supabase/migrations/0001_foundation.sql` *(Profiles, departments, auth triggers, RLS)*
2. `supabase/migrations/0002_clubs.sql` *(Clubs, memberships, leaders, announcements, RPCs)*
3. `supabase/migrations/0003_study_groups.sql` *(Study groups, atomic capacity join/leave, privacy)*
4. `supabase/migrations/0004_admin_and_dashboard.sql` *(System counts, dashboard feeds, admin RPCs)*
5. `supabase/migrations/0005_phase1_scope_alignment.sql` *(Phase 1: `profile_courses`, `profile_interests`, atomic `update_my_profile`, `list_active_clubs`, and `US-11` backend restrictions)*
6. `supabase/seed/dev_clubs.sql` *(Idempotent demo seed for the 4 official categories: Movie, Engineering, Sports, Medical)*
7. `supabase/seed/dev_study_groups.sql` *(Optional: sample study groups with relative dates)*

### 4. Supabase Auth Configuration
- Under **Authentication → URL Configuration**:
  - Set **Site URL** to `http://localhost:5173` and add `http://localhost:5173/**` to **Redirect URLs**.
- Under **Authentication → Providers → Email**:
  - Toggle **Confirm email** OFF for immediate local prototype testing, or leave ON to test verification emails.

### 5. Running & Testing
```bash
npm run dev        # Start local dev server at http://localhost:5173
npm run typecheck  # TypeScript check
npm test           # Run Vitest unit, UI, and (when configured) live RLS suites
npm run build      # Production build
```

---

## Project Documentation
- [docs/REQUIREMENTS_TRACEABILITY.md](docs/REQUIREMENTS_TRACEABILITY.md) — Phase 1 requirement & NFR traceability matrix.
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — Architectural overview, normalized profile schema, and concurrency design.
- [docs/PERMISSIONS.md](docs/PERMISSIONS.md) — RBAC, RLS, and RPC permissions matrix.
- [docs/TESTING.md](docs/TESTING.md) — Automated test inventory and manual verification checklist.
- [docs/KNOWN_LIMITATIONS.md](docs/KNOWN_LIMITATIONS.md) — Prototype boundaries, implementation limits, and deferred scope.
- [docs/DEMO_SCRIPT.md](docs/DEMO_SCRIPT.md) — Live demonstration walkthrough.
- [AI_USAGE.md](AI_USAGE.md) — Documentation of AI assistance and verification log.
