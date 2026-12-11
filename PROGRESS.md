# UKH Connect — Full-Stack Migration Progress Tracker

## Latest feature addition — UKH Lecture Timetable (AY26–27 Semester I, V-08)

Added and refined the full UKH AY26–27 Semester I (V-08, 19-Nov-2026) lecture timetable across all 10 departments (`AES`, `CIE`, `CSE`, `ENG`, `FND`, `IND`, `LAW`, `NRE`, `PIR`, `SME`) on branch `feature/schedules-refinement`:

- **Database (`V5__lecture_schedules.sql`, `V6__timetable_terms_and_preferences.sql`):** Normalized 846 extracted PDF rows into **868 lecture sessions** (including 30 by-appointment/flexible modules) in `lecture_sessions`, plus `academic_terms` (nullable `starts_on`/`ends_on`), `student_timetable_preferences`, and `student_timetable_pinned_sessions` referencing only `V1` `accounts(user_id)` and `V5` `lecture_sessions(id)`. Verified against isolated temporary schema on Neon PostgreSQL 18.7 (`ukh_demo_test`).
- **Backend REST API (`ScheduleReads.java`, `SchedulePreferenceService.java`, `ScheduleController.java`, `SpaController.java`):** Authenticated `GET /api/schedules/meta` (department → level → major hierarchy, term config, academic days `Sat`–`Thu`, total count), `GET /api/schedules` (unrestricted university-wide browsing + cohort-aware `mine=true` with cross-department elective fallback and pinned session overrides, bounded pagination), `GET`/`PUT`/`DELETE /api/schedules/preferences`, and `/schedules` SPA deep-link forwarding.
- **Frontend UI (`frontend/src/lib/schedules/*`, `frontend/src/components/schedules/*`, `Schedules.tsx`, `Dashboard.tsx`, `App.tsx`, `CampusNav.tsx`):** Modularized timetable library (`types`, `api` with multi-page `fetchAllSchedules`, account-scoped `preferences`, shared-lecture-aware `conflicts`, adaptive morning/evening `freeSlots`, RFC 5545 `ics` with 75-octet folding & semester boundaries), accessible `PlanStudyGroupModal` (focus trap/restoration, stale-state clearing, word-boundary group matching), `TodaysLecturesCard` (explicit error/Retry state, `In progress`/`Next up`/`Completed`), Load More pagination (>200 rows), and section pinning in `My Courses`.
- **Migration Guide:** Created `docs/SCHEDULES_MIGRATION_GUIDE.md` covering feature inventory, file manifest, dependency inventory, Flyway collision handling, integration points, compatibility risks, step-by-step migration procedure, and verification checklist for future `UG3-SDE/SAAJ` integration.
- **Verification:** `npm --prefix frontend run typecheck` PASS; `npm --prefix frontend test` **62/62 PASS** (10 files); `npm --prefix frontend run build` PASS; `ScheduleApiIntegrationTest` **3/3 PASS** against Neon PostgreSQL 18.7 (`ukh_demo_test`, Flyway V1–V6 applied cleanly).

## Current verified checkpoint — Phases 4 and 5 complete

On feature/fullstack-migration the regular Maven verification passed 34/34, including restart and concurrent-seat tests. BrowserIT passed separately using Spring-served Vite assets, real HTTP sessions and PostgreSQL 18.7 on ukh_demo_test. The walkthrough exercised 1280px and 375px widths, campus overview keyboard access, session restoration, single-use password recovery through a local sink, private profile separation, club/group membership, organizer removals, leadership, announcement CRUD, club administration and direct moderation. Network assertions found zero Supabase requests and zero API responses with status 500 or higher. Five Flyway migrations including synthetic fixtures applied through V4 on the owned test schema. The executable JAR contains the entry point, JavaScript and campus assets.

The locked frontend install passed from the local npm cache in an isolated directory. Typechecking, 54 Vitest cases and the production build passed. BrowserIT then passed independently through the Vite development proxy as well. The same expanded walkthrough passed on both origins. All current frontend/dist files matched their bytes in the executable JAR. The build reports a chunk larger than 500 kB. Remote CI, pixel-by-pixel design comparison, production performance and a full accessibility audit have not been run.

Reproduce from the repository root using the Fedora commands in README.md. Run the frontend build first, then Maven verify, then BrowserIT once with BROWSER_PACKAGED=1 and once with the variable unset. The tested live-suite implementation is in local commit 7d3bbe4. No further Phase 4/5 implementation is pending. To use ukh_demo for the first time, obtain explicit initialization approval. Phase 6 and remote publication remain separate decisions. The historical sections below record earlier milestones and failures. The pending approvals are development database initialization, any remote push and Phase 6. The historical schema inventory has not been verified.

### Earlier checkpoints

## 1. Project Overview

- **Objective:** Deliver a cohesive, database-backed campus clubs and course study groups web platform for the University of Kurdistan Hewlêr (UKH) using the preserved Loxoshi React UI on top of the Team SAAJ Spring Boot 3 / Java 21 domain backend and Neon PostgreSQL 18, completely eliminating operational Supabase dependencies.
- **Current Technology Stack:**
  - **Backend:** Java 21 (Temurin 21.0.13.1), Maven 3.9.11, Spring Boot 3.4.5, Spring Security (server-side HTTP sessions + CSRF), Spring Data JPA / Hibernate 6.6.13.Final, JdbcTemplate, Flyway 11.19.1, pgJDBC 42.7.5.
  - **Database:** Neon PostgreSQL 18.7 (`ukh_demo_test` for isolated schema verification; `ukh_demo` gated on explicit user approval) over direct verified TLS (`sslmode=verify-full`).
  - **Frontend:** React 19, TypeScript, Vite 8, Tailwind CSS 4, Framer Motion, React Router 7, Zod, Vitest, React Testing Library (zero Supabase dependencies).
- **Overall Implementation Status:** Phases 1–4 complete and verified; Phase 5A (React REST integration, Supabase removal, Vite proxy, and Vitest verification) complete and verified; Phase 5B (live browser E2E, Spring Boot SPA deep-link serving + Thymeleaf retirement, CI workflow & dev script) and Phase 6 documentation preparation remaining.
- **Current Development Checkpoint:**
  - **Repository:** `/home/aland/Saaj-demo` (`origin` -> `https://github.com/UG3-SDE/Saaj-demo.git`, `upstream` push `DISABLED`).
  - **Branch:** `feature/fullstack-migration`.
  - **Verified Milestones:**
    - `88db708` — Phase 3 identity & private profiles.
    - `3bbcc5d` — Phase 4 REST APIs, V4 Flyway migration, and DB/entity safety fixes (**33/33 Java tests passing**, 0 residual schemas).
    - `ea90deb` — Phase 5A React REST integration & complete operational Supabase removal (**52/52 Vitest tests passing**, 0 skips, clean `tsc -b` & `vite build`). Frontend suite re-run at HEAD during the 2026-12-06 audit: typecheck clean, 52/52 passing. Frontend tests use mocked `fetch`; no live frontend-to-backend run has occurred.

---

## 2. Migration Phase Tracker

| Phase | Scope | Status | Gate / Milestone Notes |
|---|---|---|---|
| **Phase 1** | Repository integration & visual/test baselines | Completed | Merged into `Saaj-demo` `main` via PR #77 (`cd483e7`). Preserves SAAJ and Loxoshi Git histories and attributions. |
| **Phase 2** | PostgreSQL 18 persistence & concurrency | Completed | Merged into `Saaj-demo` `main` (`cd483e7`). Flyway V1/V1.1/V2, Hibernate validation, row-locked seat allocation, isolated schema tests. |
| **Phase 3** | Authentication, sessions, recovery & profiles | Completed | Committed locally at `88db708`. Server-side sessions, CSRF, BCrypt, rate limiting, single-use SHA-256 reset tokens, private/peer student profiles. |
| **Phase 4** | REST APIs, DB refinements & backend workflows | Completed | Committed locally at `3bbcc5d`. V4 migration, DB/entity fixes, full REST API contract, and 33/33 Java tests verified on PostgreSQL 18.7. |
| **Phase 5** | React integration & operational Supabase removal | In Progress (Phase 5A Done; Phase 5B Next) | **Done:** Typed REST client, `@supabase/supabase-js` & `frontend/supabase/` & `rls.*.test.ts` removed, all React pages wired, Vite `/api` proxy, 52/52 Vitest tests & build verified. **Remaining:** Live browser E2E, Spring SPA static/deep-link serving + Thymeleaf retirement, CI & Fedora dev script. |
| **Phase 6** | Production readiness planning (do not execute yet) | Pending | Document security, load-testing, deployment, monitoring, backup, accessibility, and NFR-03 pilot plan after Phase 5B. |

### Phase Checkboxes

- [x] Phase 1 — Repository integration
- [x] Phase 2 — PostgreSQL persistence
- [x] Phase 3 — Authentication and profiles
- [x] Phase 4 — REST APIs and database correctness refinements
- [ ] Phase 5 — React integration and complete Supabase removal *(5A frontend rewrite, Supabase removal & Vitest suite complete; 5B browser E2E, SPA serving & CI update remaining)*
- [ ] Phase 6 — Production readiness documentation (preparation only; execution requires separate approval)

---

## 3. Feature Tracker

### Authentication
- [x] Backend registration, login, session restoration, logout, and password recovery (`/api/auth/**`)
- [x] Frontend `AuthProvider`, `AuthPages` (`Login`, `Register` with auto-sign-in, `ForgotPassword`, `UpdatePassword` `#token=` reset), and `CampusNav` logout wired to Spring Boot without Supabase warnings
- [ ] Live browser E2E verification of registration, login, session refresh, logout, and `.migration-work/mail/` password reset

### Student Profiles
- [x] Backend self/peer profile endpoints (`/api/profiles/me`, `/api/profiles/{id}`) and transactional validation
- [x] Frontend `Account`, `EditProfile`, and `StudentProfile` wired to Spring Boot REST APIs with aligned validation (`1..50` name, `1..100` department, years `1..6`, max `20` courses/interests of `1..50` chars, decimal `Long` IDs)
- [ ] Live two-account browser E2E privacy verification

### Clubs
- [x] Backend `Club`, `ClubService`, `ClubController`, JPA equality fix, `@Fetch(FetchMode.SUBSELECT)`, student existence check, and V4 `short_description`
- [x] Frontend `Clubs`, `ClubDetail`, `MyClubs` wired to `/api/clubs/**` (keeping US-11 deferred)
- [ ] Live browser E2E verification of club discovery, join/leave, and leader description edits

### Announcements
- [x] Backend `Announcement`, `AnnouncementService`, `AnnouncementController`, V4 authorship/timestamps, and permanent leader deletion vs. audit-locked moderation hiding
- [x] Frontend club announcement CRUD and dashboard feed wired to `/api/clubs/{id}/announcements` and `/api/announcements/{id}`
- [ ] Live browser E2E verification of announcement publishing, editing, deletion, and visibility restrictions

### Study Groups
- [x] Backend `Group` (`setId` removed), `GroupService` (SQL filtering + row-locked seat allocation + organizer participant removal), and `StudyGroupController`
- [x] Frontend `StudyGroups`, `StudyGroupDetail`, `CreateStudyGroup`, `MyStudyGroups` wired to `/api/study-groups/**` with explicit `Asia/Baghdad` (`+03:00`) wall-time anchoring (`baghdadInputToIso`)
- [ ] Live browser E2E verification of group creation, participation, roster privacy, and organizer controls

### Dashboards
- [x] Backend `GET /api/dashboard` aggregation endpoint
- [x] Frontend `Dashboard` and `LeaderDashboard` wired to Spring Boot REST APIs
- [ ] Live browser E2E verification of personalized dashboard states

### Administration
- [x] Backend `AdminService` and `AdminController` (`/api/admin/**`) enforcing server-side admin verification on every read and write
- [x] Frontend `AdminDashboard` wired to `/api/admin/**`, including club create/edit/archive/restore, leader assign/revoke (`US-13`), and direct announcement/group moderation + audit log (`US-14`)
- [ ] Live browser E2E verification of admin governance, moderation, and non-admin access denial

### Frontend Integration & Supabase Removal
- [x] Centralized typed REST client (`frontend/src/lib/api.ts`) with cookie credentials, CSRF token management, `ProblemDetail` error parsing, `AbortSignal`, and 401 session-expiration handling
- [x] Complete removal of `@supabase/supabase-js` (`package.json` & `package-lock.json`), `frontend/src/lib/supabase.ts`, `frontend/.env.example`, `frontend/supabase/`, and hosted `rls.*.test.ts` suites
- [x] Zero operational Supabase strings in `frontend/src`, `frontend/dist`, `package.json`, and `package-lock.json`
- [ ] Preserved 3D/photographic campus landing experience, animations, responsive components, and reduced-motion fallbacks *(landing source untouched, but NOT browser-verified; returning-user dashboard-without-intro behaviour is not implemented)*

### Database
- [x] Flyway `V1`, `V1.1`, `V2`, `V3`, and `V4` verified on Neon PostgreSQL 18.7 (`ukh_demo_test`)
- [x] Hardened `TestDatabase` / `DatabaseTest` temporary schema tracking (`OWNED_SCHEMAS` + shutdown hook); 0 residual schemas
- [ ] Present `ukh_demo` development database initialization plan for explicit user approval after Phase 5B browser E2E passes

### Security
- [x] Server-side HTTP sessions, session ID rotation, CSRF enforcement, BCrypt, SHA-256 single-use recovery tokens, rate limiting, role/ownership validation, and 5-way HTTP seat-contention verification
- [x] Frontend CSRF header handling and session-expiration state clearing

### Testing
- [x] Backend Java suite: **33 passed, 0 failed, 0 skipped** (`mvn clean verify` on `ukh_demo_test`)
- [x] Frontend Vitest suite: **52 passed, 0 failed, 0 skipped** across 9 test files (`npm test`), plus clean `npm run typecheck` and `npm run build`
- [ ] Browser E2E verification (`1280px` desktop & `375px` mobile) against `ukh_demo_test`

### Deployment, CI & Documentation
- [x] Vite dev/preview `/api` proxy (`frontend/vite.config.ts`)
- [ ] Spring Boot same-origin SPA static & deep-link serving (`SpaController`) + retirement of legacy Thymeleaf pages (`HomeController`, `templates/`) + `SpaRoutingTest` & `PersistenceRestartTest` HTTP update
- [ ] Update `.github/workflows/automated-tests.yml` with Node 24 + frontend `npm ci`, `typecheck`, `test`, and `build`
- [ ] Add credential-free Fedora local dev helper script and update `README.md` + `frontend/docs/*`
- [ ] Document Phase 6 production-readiness plan

---

## 4. Verification Dashboard

| Verification Area | Current Recorded Status | Evidence / Notes |
|---|---|---|
| **Toolchain** | Verified | Temurin Java `21.0.13.1`, Maven `3.9.11`, Node `v24.22.3`, npm `11.19.1`. |
| **Backend Tests (Java)** | **33 passed, 0 failed, 0 skipped** | Verified at `3bbcc5d` via `mvn clean verify` on Neon PostgreSQL 18.7 (`ukh_demo_test`). |
| **Frontend Typecheck** | **Passing (0 errors)** | `npm --prefix frontend run typecheck` (`tsc -b --noEmit`). |
| **Frontend Tests (Vitest)** | **52 passed, 0 failed, 0 skipped** | 9 test suites (`api.auth`, `campus.experience`, `clubs.phase1`, `clubs.unit`, `dashboard`, `login`, `profiles.phase1`, `studyGroups.unit`, `unit`). |
| **Frontend Production Build** | **Passing** | `npm --prefix frontend run build` -> `frontend/dist/` built in 642ms; zero Supabase strings in bundle. (Vite notes a 522 kB main chunk optimization candidate for Phase 6.) |
| **Browser End-to-End Tests** | Unexecuted (next step in Phase 5B) | To be run against Spring Boot + isolated `ukh_demo_test` schema across `1280px` and `375px`. |
| **Database Verification** | **Passing** (`ukh_demo_test`) | PostgreSQL `18.7`, `sslmode=verify-full`, Flyway V1–V4 + Hibernate `validate` clean, 0 leaked `test_*` schemas. `ukh_demo` untouched. |
| **GitHub Actions CI** | Unexecuted / pending Node step addition | Update `.github/workflows/automated-tests.yml` locally in Phase 5B; do not push without approval. |

---

## 5. Development History

| Date | Reference | Summary |
|---|---|---|
| 2026-12-06 | `f44e470` | Imported Loxoshi React frontend under `frontend/` with preserved commit history and attributions. |
| 2026-12-06 | `6403142`, `2cd5747`, `cd483e7` | Integrated SAAJ PR #62 PostgreSQL persistence, verified isolated Neon PostgreSQL 18.7 schemas and concurrency, merged Phases 1–2 into `Saaj-demo` `main`. |
| 2026-12-06 | `2e1774c`, `88db708` | Imported PR #63 profile tests and implemented Phase 3 Spring Security sessions, BCrypt credentials, password recovery, and private/peer student profiles (26 Java tests passing). |
| 2026-12-06 | `3bbcc5d` | Completed Phase 4 REST APIs, finalized `V4__portal_fields_and_indexes.sql`, resolved Section 6 DB/entity safety & performance issues, and verified 33/33 Java tests with 0 residual schemas on `ukh_demo_test`. |
| 2026-12-06 | `ea90deb` (Phase 5A) | Implemented typed REST client (`api.ts`), removed `@supabase/supabase-js` and all operational Supabase files, wired all React routes/components (including US-13/US-14 admin controls & Baghdad `+03:00` time anchoring), configured Vite `/api` proxy, and verified 52/52 Vitest tests + clean production build. |

---

## 6. Remaining Work

### Unfinished / Remaining Phase 5B & Phase 6 Preparation Tasks
1. **Live Browser E2E Verification (`ukh_demo_test`):** Run full browser workflows (`1280px` & `375px`) against Spring Boot + an isolated temporary schema on `ukh_demo_test`, confirming zero Supabase network traffic.
2. **Same-Origin SPA Serving & Thymeleaf Retirement:** Serve `frontend/dist` from Spring Boot with SPA deep-link routing (`SpaController`), retire obsolete Thymeleaf `HomeController` + `src/main/resources/templates/`, replace `HomeControllerTest` with `SpaRoutingTest`, update `PersistenceRestartTest` HTTP check (lines 102–107), and re-verify `mvn clean verify`.
3. **CI, Local Dev Script & Docs:** Update `.github/workflows/automated-tests.yml` with Node/frontend steps, add credential-free Fedora startup/test script, update `README.md` and `frontend/docs/*` operational docs, and write Phase 6 readiness documentation.
4. **Development DB Approval Gate:** Present exact proposed `ukh_demo` Flyway initialization command and wait for explicit user approval.

### Deferred Requirements (By Specification)
- **US-11:** Club leader viewing full club member list and removing ordinary club members.
- **US-14 student reporting queue:** Student-submitted report workflow (direct admin moderation is complete).
- **W-01, W-02, W-03:** Real-time chat, file uploads, and gamification.

### Pending User Approvals
- **Development database (`ukh_demo`) initialization** — do not run without explicit approval.
- **GitHub push** — do not push commits without explicit approval.
- **Phase 6 execution** — document only; do not execute without approval.

---

## 7. Audit & Handover Checkpoint (Claude Sonnet 5.5, 2026-12-06)

Full detail is in the "Audited checkpoint" section of `MIGRATION_PROGRESS.md`. Summary:

**Verified:** branch/remotes safe (`upstream` push `DISABLED`, nothing pushed); working tree was clean; no running processes; backend source unchanged since `3bbcc5d`; surefire reports show 33/33 Java tests passing; frontend typecheck clean and 52/52 Vitest passing at HEAD.

**Corrections to earlier text:**
- Supabase is gone from operational code only. `README.md`, `frontend/README.md` and `frontend/docs/*` still describe it and are now wrong.
- Frontend tests are mocked; the React-to-Spring contract has never been run end to end.
- No browser verification has happened; the returning-user "skip the landing intro" requirement is not implemented.
- Test-schema cleanup is evidenced for one earlier run only; a final read-only scan was declined by the user, so it is **unverified**.
- Error mapping in `ApiErrors` is broad and may echo unexpected exception messages.

**Test status (honest):**

| Suite | Result | Notes |
|---|---|---|
| Java (`mvn clean verify`, `ukh_demo_test`) | 33 passed / 0 failed / 0 skipped | From surefire reports; not re-run during audit |
| Java, first Phase 4 attempt | 31 passed / 2 failed | Fixed (flush ordering); superseded by the passing run |
| Frontend typecheck | pass | Re-run at HEAD |
| Frontend Vitest | 52 passed / 0 failed / 0 skipped | Re-run at HEAD; all mocked |
| Frontend production build | pass (Carbon's run) | Not re-run; 522 kB main chunk warning |
| Browser E2E (375 px / 1280 px) | **not executed** | |
| Live React-to-Spring contract run | **not executed** | |
| GitHub Actions | **not executed / workflow not updated** | |
| Leaked-schema scan of `ukh_demo_test` | **not executed (declined)** | |
| 43 deleted hosted RLS tests | **not mapped to replacements in writing** | Partially covered by Java integration tests |

**Exact next steps (in order):**
1. Read-only check of `ukh_demo_test` for leftover `test_<32 hex>` schemas (needs user approval to run).
2. Build a test-scope launcher that starts Spring Boot on an owned temporary schema, then run the live browser E2E and fix any contract mismatches.
3. Implement same-origin SPA serving with deep-link fallback, then retire Thymeleaf and update `HomeControllerTest` and `PersistenceRestartTest`.
4. Implement returning-user dashboard access without replaying the intro.
5. Write the RLS-to-Java coverage mapping and decide the admin-authoring differences.
6. Rewrite `README.md`, `frontend/README.md`, `frontend/docs/*`; update the CI workflow; add the Fedora dev script.
7. Tighten `ApiErrors`; then present the `ukh_demo` initialization plan for approval.

**Pending approvals:** `ukh_demo` initialization; any GitHub push; Phase 6 execution. None requested or performed.

## Resumed checkpoint — returning users and frontend CI

Resumed from clean dc48db2. The 33 passing Java Surefire cases and unchanged backend since 3bbcc5d establish the recorded Phase 4 gate. The SDK, runtime adapters and hosted suites are absent. Returning authenticated visitors now redirect from the public root before mounting the campus animation. Anonymous landing tests wait for session restoration. Typecheck, 52/52 Vitest tests and Vite production build passed locally. CI now includes Node 24, locked install, typecheck, tests and build. Remote CI has not run. Next verify real browser workflows on an owned test schema, package and test the SPA, and update development instructions. Historical schema inventory remains unverified.

### Directory pagination checkpoint

Club, group, participant, announcement and admin lists now follow the REST hasMore flag before applying the existing UI filters. Each HTTP request retains its bounded page size. Typecheck, 53 Vitest cases and the Vite production build passed. The live walkthrough exposed a separate default study-group SQL failure that the earlier 33-case Java gate missed. Verify the repaired query, then repeat the same-origin administrator and student walkthrough.

### Phase 4 REST regression verification

Corrected the SQL fragment boundary used by the study-group directory and admin group listing. All three PortalApiIntegrationTest workflows passed against an owned PostgreSQL 18 ukh_demo_test schema, including new authenticated default and upcoming/mine reads and the five-way seat claim. See docs/requirements/hosted-policy-coverage.md for all 43 original policy cases, including endpoint restrictions with indirect coverage. Next verify the compiled React application, recovery and moderation in a live browser.

### Keyboard, profile and moderation UI checkpoint

The campus overview now moves focus inside the dialog, cycles it and restores it on Escape. The profile form waits for its persisted values before accepting input. A regression run had caught the old display name being reinserted during typing. The administrator can reveal records beyond the first ten for moderation. Typecheck, all 53 Vitest cases and the production build passed together after the fixes. Next finish the live same-origin, development-proxy and restart checks.

### Same-origin routing and restart checkpoint

Removed the superseded Thymeleaf demo and moved the compiled Vite site into Spring Boot static resources. Existing history retains the original templates and authors. All three SpaRoutingTest cases passed (including refresh, assets and JSON authentication errors). PersistenceRestartTest passed after restarting Spring on the same schema, signing in over HTTP and reading the persisted club via the REST directory. Development startup and verification commands are in README.md. The development URL guard was exercised with the Maven launch mocked, without a development database connection. Next finish the expanded browser suite on both origins and the full Maven regression gate.

### Archived study groups

The frontend preserves the archived state returned by Spring, suppresses inactive controls and excludes archived sessions from student discovery. Previously a future archived session could be labelled available to an administrator. Typecheck, all 54 Vitest cases and the Vite production build passed. The expanded database-backed browser walkthrough is the remaining integration gate.
