# Known Limitations & Scope Boundaries

As a personal prototype aligned with the official UKH Connect semester specification, the following boundaries and implementation constraints apply:

## 1. Deferred & Excluded Scope (Corrected P2/P3 Backlog)
- **`US-11` Deferred (Club Leader Member List & Removal)**: Ordinary club-member roster viewing and member removal by club leaders are classified as *Won't This Time* in the corrected backlog. Both the frontend UI and club-leader backend permissions for this feature have been removed (`0005_phase1_scope_alignment.sql`). Ordinary student self-leave (`US-04`) and study-group organizer participant removal (`US-10`) remain active.
- **No Real-Time Chat (`W-01`), File Uploads (`W-02`), or Gamification (`W-03`)**: Explicitly excluded from the semester MVP.
- **No Student Moderation Report Queue (`US-14`)**: Content moderation is restricted to direct administrator actions (scheduled for a later phase of this prototype roadmap).

## 2. Student Profiles & Course Lists (`US-02`)
- **No Official UKH Course Catalogue / SIS Integration**: Because no authoritative university curriculum feed or Moodle/SIS integration is connected, courses and interests are student-managed text tags validated for length, whitespace, and case-insensitive uniqueness.
- **Documented Implementation Limits**: Profiles allow up to **20 courses** (`1–80` characters each) and **20 interests** (`1–60` characters each) per student. Department options in `public.departments` are clearly labelled demonstration entries (`Demo: ...`).

## 3. Database Migration & Testing Boundaries
- **Manual SQL Editor Application**: Hosted Supabase migrations are versioned SQL scripts in `supabase/migrations/` and are not auto-applied by the frontend build. Migration `0005_phase1_scope_alignment.sql` (and updated `supabase/seed/dev_clubs.sql`) must be executed in the Supabase SQL Editor for live hosted enforcement of `US-02` courses/interests, `list_active_clubs`, and `US-11` restrictions.
- **Performance Benchmarking (`NFR-01`)**: Queries and indexes are structured for single-round-trip sub-second execution, and smoke timings are recorded during testing, but a formal 100-query seeded load benchmark under pilot hosting conditions has not yet been executed.
- **Administrator Bootstrap**: Initial administrator privileges require a manual SQL insert into `public.admins` in the Supabase SQL Editor.
