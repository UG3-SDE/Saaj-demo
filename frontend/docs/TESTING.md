# Testing & Verification

## 1. Automated Test Suites (`npm test`)

Run all unit, component, and (when `.env.local` includes service-role test credentials) live Supabase RLS/RPC integration tests:

```bash
npm run typecheck
npm test
npm run build
```

### Suite Inventory
- `tests/unit.test.ts` — `Asia/Baghdad` timezone formatting and core registration/profile Zod validation.
- `tests/login.test.tsx` — Accessible validation errors on the authentication form.
- `tests/campus.experience.test.tsx` — Unified photorealistic campus landing, perspective selector, portal-anchored camera choreography, bounds safety (`16:9` & `390×844`), and Login/Sign Up transitions.
- `tests/dashboard.test.tsx` — Personal upcoming session ordering and filtering on the student dashboard.
- `tests/clubs.unit.test.ts` — `filterClubs`, `filterActiveClubs`, case-insensitive name/category search, archived exclusion, and official demonstration category coverage (*Movie*, *Engineering*, *Sports*, *Medical*).
- `tests/studyGroups.unit.test.ts` — Study-group derived status and discovery filters.
- `tests/profiles.phase1.test.tsx` — **Phase 1 (`US-02`)**: whitespace normalization, case-insensitive duplicate rejection, empty states, owner-only email display, keyboard/button course & interest tag editing, unsaved-input retention on save failure, peer `/profiles/:id` privacy (no email, no Edit button), invalid/missing profile handling, and anonymous redirect.
- `tests/clubs.phase1.test.tsx` — **Phase 1 (`US-03` & Deferred `US-11`)**: active-only club discovery, category & search filtering, **Reset filters** behaviour, empty vs load-error distinction, removal of club-leader member roster/removal UI, retention of `US-05`/`US-06` leader controls, and retention of `US-10` study-group participant removal + profile links.
- `tests/rls.profiles.test.ts` — **Live Supabase RLS (`US-02`, `NFR-06`, `NFR-07`)**: auto-profile trigger, own-profile update, cross-user update rejection, anonymous denial, zero email/role exposure, plus Phase 1 (`0005`) atomic `update_my_profile`, transaction rollback on invalid tags, and `profile_courses`/`profile_interests` cross-user write denial.
- `tests/rls.clubs.test.ts` — **Live Supabase RLS/RPC (`US-03`–`US-06`, `US-11`)**: join/leave, duplicate/archived rejection, leader leave block, scoped announcements & description edits, plus Phase 1 (`0005`) denial of `remove_club_member` and full `club_memberships` roster reads for ordinary club leaders, and `list_active_clubs` archived exclusion.
- `tests/rls.studyGroups.test.ts` — **Live Supabase RLS/RPC (`US-07`–`US-10`)**: atomic study-group creation, join/leave, capacity enforcement, participant roster privacy, and cancelled-group rejection.

> **Note on Live Migration Detection**: Tests inside `rls.profiles.test.ts` and `rls.clubs.test.ts` that specifically require `0005_phase1_scope_alignment.sql` probe whether `0005` has been applied to the target Supabase database. Before `0005` is applied manually in the SQL Editor, those 6 assertions are explicitly marked **skipped** (never falsely reported as passed); once `0005` is applied, they execute automatically on the next `npm test` run.

---

## 2. Manual Verification Checklist (Phase 1)
- [ ] Apply `supabase/migrations/0005_phase1_scope_alignment.sql` and `supabase/seed/dev_clubs.sql` in the Supabase SQL Editor, then re-run `npm test` to confirm the 6 migration-0005 live RLS tests execute and pass (`0 skipped`).
- [ ] Sign in, open `/account/edit`, add/remove courses and interests using both `Enter` and the **Add** buttons, save, and verify `/account` displays all fields within 2 seconds.
- [ ] Sign in with a second test account, navigate to `/clubs`, click an active club, click a leader or announcement author name to open `/profiles/:id`, and confirm courses/interests appear while email and **Edit profile** do not.
- [ ] On `/clubs`, test searching + filtering across *Movie*, *Engineering*, *Sports*, and *Medical*, trigger `"No clubs match your search."`, and verify **Reset filters** restores all active clubs while archived clubs remain hidden.
- [ ] Inspect `/account`, `/account/edit`, `/profiles/:id`, and `/clubs` at `375px` mobile width and `>=1280px` desktop width with keyboard-only `Tab` navigation.
