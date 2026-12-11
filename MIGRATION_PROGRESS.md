# UKH Connect migration handoff

## Latest feature addition — UKH Lecture Timetable (AY26–27 Semester I, V-08)

Added and refined full-stack lecture timetable support for all 10 UKH departments from `AY26–27_Semester_I_Timetable-_V08.zip` on branch `feature/schedules-refinement`:

- **Migrations:** `V5__lecture_schedules.sql` (868 normalized sessions) and `V6__timetable_terms_and_preferences.sql` (`academic_terms`, `student_timetable_preferences`, `student_timetable_pinned_sessions`). Verified via Flyway on Neon PostgreSQL 18.7 (`ukh_demo_test`, isolated temporary schema).
- **Backend:** `ScheduleReads.java`, `SchedulePreferenceService.java`, `ScheduleController.java` (`GET /api/schedules/meta`, `GET /api/schedules`, `GET/PUT/DELETE /api/schedules/preferences`), `SpaController.java` (`/schedules`), and `ScheduleApiIntegrationTest.java` (**3/3 passing** on `ukh_demo_test`).
- **Frontend & Migration Docs:** Modular `frontend/src/lib/schedules/*` (`types`, `api`, `preferences`, `conflicts`, `freeSlots`, `ics`), `frontend/src/components/schedules/*` (`PlanStudyGroupModal`, `TodaysLecturesCard`), `Schedules.tsx`, `Dashboard.tsx`, `frontend/tests/schedules.test.tsx`, and `docs/SCHEDULES_MIGRATION_GUIDE.md`. Verified: `tsc -b --noEmit` PASS, Vitest **62/62 PASS** (10 files), `vite build` PASS.

## Current verified checkpoint — Phases 4 and 5 complete

On feature/fullstack-migration the regular Maven verification passed 34/34, including restart and concurrent-seat tests. BrowserIT passed separately using Spring-served Vite assets, real HTTP sessions and PostgreSQL 18.7 on ukh_demo_test. The walkthrough exercised 1280px and 375px widths, campus overview keyboard access, session restoration, single-use password recovery through a local sink, private profile separation, club/group membership, organizer removals, leadership, announcement CRUD, club administration and direct moderation. Network assertions found zero Supabase requests and zero API responses with status 500 or higher. Five Flyway migrations including synthetic fixtures applied through V4 on the owned test schema. The executable JAR contains the entry point, JavaScript and campus assets.

The locked frontend install passed from the local npm cache in an isolated directory. Typechecking, 54 Vitest cases and the production build passed. BrowserIT then passed independently through the Vite development proxy as well. The same expanded walkthrough passed on both origins. All current frontend/dist files matched their bytes in the executable JAR. The build reports a chunk larger than 500 kB. Remote CI, pixel-by-pixel design comparison, production performance and a full accessibility audit have not been run.

Reproduce from the repository root using the Fedora commands in README.md. Run the frontend build first, then Maven verify, then BrowserIT once with BROWSER_PACKAGED=1 and once with the variable unset. The tested live-suite implementation is in local commit 7d3bbe4. No further Phase 4/5 implementation is pending. To use ukh_demo for the first time, obtain explicit initialization approval. Phase 6 and remote publication remain separate decisions. The historical sections below record earlier milestones and failures. The pending approvals are development database initialization, any remote push and Phase 6. The historical schema inventory has not been verified.

### Earlier checkpoints

**Checkpoint:** Phase 4 is complete, verified (33/33 Java tests passing on Neon PostgreSQL 18.7), and committed locally (`3bbcc5d`). Phase 5A (React REST client, complete operational Supabase removal, Vite `/api` proxy, and Vitest suite update) is complete, verified (**52/52 frontend tests passing, 0 skips**, clean `tsc -b` + `vite build`, zero operational Supabase references), and committed locally as `ea90deb` on `feature/fullstack-migration`. **See the "Audited checkpoint" section at the end of this file: it corrects several claims made in this document and lists everything still unverified.** Phase 5B (live browser E2E against `ukh_demo_test`, Spring Boot same-origin SPA static/deep-link serving + Thymeleaf retirement, CI workflow update, local Fedora dev script, and `README.md` update) and Phase 6 documentation preparation remain.

## Repository isolation and Git state

- Work exclusively in `/home/aland/Saaj-demo`. Current branch is `feature/fullstack-migration`.
- Permitted GitHub remote: `origin` -> `https://github.com/UG3-SDE/Saaj-demo.git` (fetch & push). `upstream` (`https://github.com/UG3-SDE/SAAJ.git`) push URL MUST remain `DISABLED`.
- Never modify `/home/aland/SAAJ`, `/home/aland/loxoshi`, or their GitHub repositories in any way.
- Preserve all original commits, authorship, licensing (`frontend/docs/ATTRIBUTION.md`), and AI-use disclosures (`frontend/AI_USAGE.md`).
- Never push to GitHub without explicit user approval. Never force push or rewrite history.
- Never print, log, or commit credential values from `/home/aland/.config/saaj-demo/db.env`.
- Never initialize or migrate `ukh_demo` without explicit user approval. Use only isolated temporary schemas in `ukh_demo_test` for verification until `ukh_demo` is explicitly approved.

| Commit / Ref | Meaning |
|---|---|
| `ea90deb` (HEAD at Carbon's stop; docs-only audit commit follows it) | Replaces all operational Supabase usage in `frontend/` with typed Spring Boot REST client (`api.ts`), configures Vite `/api` proxy, updates Vitest suites (52/52 passing, 0 skipped), and updates handoff/progress docs. |
| `3bbcc5d` | Completes Phase 4 REST APIs (`ClubController`, `AnnouncementController`, `StudyGroupController`, `DashboardController`, `AdminController`), `AnnouncementService`, `V4__portal_fields_and_indexes.sql`, Section 6 DB/entity correctness fixes, and 33-test verification gate on Neon PostgreSQL 18.7. |
| `88db708` | Phase 3 session-based identity, BCrypt credentials, password recovery, and private/peer student profiles. |
| `2e1774c` | Imports PR #63 US-02 profile tests (`sinaahmad045`). |
| `cd483e7` | `origin/main` merging Phases 1 and 2 (PR #77). |

## Current architecture

- **Backend (`src/main/java/edu/ukh/connect/`):**
  - Java 21, Spring Boot 3.4.5, Spring Security (server-side HTTP session cookies + session-backed CSRF tokens + session ID rotation on login + `credential_version` session invalidation on password reset + per-IP `AuthenticationLimits`).
  - Domain models (`model/`), repositories (`repository/`), transactional services (`service/`: `ClubService`, `MembershipService`, `AnnouncementService`, `GroupService`, `AdminService`), identity endpoints (`identity/`), and portal REST endpoints + bounded JDBC read projections (`api/`: `PortalReads`, `ClubController`, `AnnouncementController`, `StudyGroupController`, `DashboardController`, `AdminController`).
  - Legacy Thymeleaf `HomeController` (`GET /`, `GET /about`) is still intact pending Phase 5B live browser verification and SPA static-serving cutover.
- **Database (`src/main/resources/db/`):**
  - Neon PostgreSQL 18.7 over direct TLS (`sslmode=verify-full&sslrootcert=/etc/ssl/certs/ca-certificates.crt`), HikariCP bounded pool (`maximum-pool-size=5`, `minimum-idle=0`), Hibernate 6.6.13 (`ddl-auto=validate`, `open-in-view=false`), Flyway 11.19.1.
  - Versioned migrations: `V1__campus_schema.sql`, `V1_1__synthetic_campus.sql` (demo/test fixture), `V2__index_club_announcements.sql`, `V3__account_recovery.sql`, `V4__portal_fields_and_indexes.sql`.
- **Frontend (`frontend/`):**
  - React 19, TypeScript, Vite 8, Tailwind CSS 4, Framer Motion, React Router 7, Zod.
  - Zero `@supabase/supabase-js` dependency. All HTTP communication goes through `frontend/src/lib/api.ts` (`credentials: 'same-origin'`, automatic `GET /api/auth/csrf` header injection on mutations, RFC 9457 `ProblemDetail` error parsing, `AbortSignal`, 401 session-expiration listener, no automatic write replay).
  - Vite dev server (`127.0.0.1:5173`) and preview server (`127.0.0.1:4173`) proxy `/api` to `http://127.0.0.1:8080` (`VITE_API_PROXY_TARGET`).

## Completed milestones in this session

### 1. Phase 4 & Section 6 Database Fixes (`3bbcc5d`)
- **Database & JPA correctness:**
  - Removed public `Group.setId(Long)` setter on `@GeneratedValue(IDENTITY)` entity; added `ClubTest.generatedEntityIdentifiersHaveNoPublicSetters` checking `Group`, `Club`, `User`, `Student`, `Announcement`, and `ClubMembership`.
  - Fixed `Club.equals()` / `Club.hashCode()` to use non-null ID equality (`clubId != null && clubId.equals(other.getClubId())`) and stable `Club.class.hashCode()`; added `ClubTest.transientClubsAreDistinctAndHashCodeRemainsStable`.
  - Added `@Fetch(FetchMode.SUBSELECT)` on `Club.leaderIds` and `Club.memberIds` to eliminate 2N eager collection queries while preserving `FetchType.EAGER` outside transactions.
  - Added `UserRepository.existsStudentById` validation before `ClubService.joinClub`, `MembershipService.joinClub`, `AdminService.assignClubLeader`, `GroupService.createGroup`, and `GroupService.joinGroup` (`GroupServiceTest.rejectsNonexistentStudentsAndFiltersAvailableGroupsInSql`).
  - Replaced in-memory `getAllGroups()` filtering and N+1 `participants.count()` calls in `GroupService.searchGroups` with indexed SQL queries (`GroupRepository.searchActive`, `countUpcomingOpen`).
  - Hardened `TestDatabase` & `DatabaseTest` with `OWNED_SCHEMAS` (`^test_[0-9a-f]{32}$`), idempotent `close()`, and JVM shutdown hook (`TestDatabaseUrlTest.rejectsUnownedOrSharedSchemaNamesFromCleanup`).
- **Schema V4 (`V4__portal_fields_and_indexes.sql`):**
  - Added `clubs.short_description varchar(160) not null default ''` (backfilled from `left(description, 160)`), `study_groups.title varchar(120)` and `description varchar(2000) not null default ''`, `announcements.author_id` and `updated_at`, and 8 targeted indexes (`clubs_active_category`, `club_memberships_by_student`, `club_leaders_by_student`, `group_participants_by_student`, `study_groups_directory`, `study_groups_by_club`, `study_groups_by_organizer`, `moderation_records_by_group`).
  - Ordinary unmoderated announcements deleted by an assigned club leader (`DELETE /api/announcements/{id}`) are permanently removed (`US-06 AC2`), while moderated announcements (`POST /api/admin/announcements/{id}/hide`) remain in `announcements` + `moderation_records` and reject leader edits/deletes (`409 Conflict`).

### 2. Phase 5A Frontend Integration & Supabase Removal
- Created `frontend/src/lib/api.ts` and `frontend/src/lib/admin.ts`.
- Replaced Supabase across `authContext.ts`, `auth.tsx`, `schemas.ts`, `time.ts`, `profile.ts`, `useProfile.ts`, `clubs.ts`, `useClubs.ts`, `studyGroups.ts`, `useStudyGroups.ts`, `CampusNav.tsx`, `AuthPages.tsx`, `Account.tsx`, `EditProfile.tsx`, `ClubDetail.tsx`, `CreateStudyGroup.tsx`, `StudyGroupDetail.tsx`, `Dashboard.tsx`, and `AdminDashboard.tsx`.
- Aligned frontend schemas with server limits: display name `1..50`, department `1..100`, study year `1..6`, courses/interests max `20` items of `1..50` chars, club short description `0..160`, club full description `1..500`, password `8` chars min and `<=72` UTF-8 bytes, decimal positive `Long` IDs (`/^[1-9]\d{0,18}$/`).
- Anchored `datetime-local` study-group inputs explicitly to `Asia/Baghdad` (`+03:00`) via `baghdadInputToIso` and `isoToBaghdadInput` in `time.ts` (`NFR-04`, P3 Risk R9).
- Extended `AdminDashboard.tsx` with club editing (`PUT /api/admin/clubs/{id}`), leader revocation (`DELETE /api/admin/clubs/{id}/leaders/{studentId}`), and direct content moderation + audit log (`POST /api/admin/announcements/{id}/hide`, `POST /api/admin/study-groups/{id}/{cancel,archive}`, `GET /api/admin/moderation`) for `US-13` and `US-14`.
- Removed `@supabase/supabase-js` from `frontend/package.json` & `frontend/package-lock.json` (`npm prune` removed 9 packages), and deleted `frontend/src/lib/supabase.ts`, `frontend/.env.example`, `frontend/supabase/`, and `frontend/tests/rls.{profiles,clubs,studyGroups}.test.ts`.
- Added `frontend/tests/api.auth.test.tsx` (6 integration-style component/client tests) and updated existing Vitest suites.

## Implemented HTTP API endpoint inventory

All `/api/**` endpoints except `GET /api/auth/csrf` and `POST /api/auth/{register,login,recovery,reset}` require an authenticated session (`401`). All `POST`/`PUT`/`DELETE` routes require `X-CSRF-TOKEN` (`403`). IDs are decimal strings in JSON and `Long` in Java. Timestamps carry `+03:00` (`Asia/Baghdad`). Errors return `application/problem+json`.

| Method & Path | Access & Summary |
|---|---|
| `GET /api/auth/csrf` | Public. Returns `{token, headerName, parameterName}`. |
| `POST /api/auth/register` | Public + CSRF + rate limit. `{email, password, displayName}` -> `201`. |
| `POST /api/auth/login` | Public + CSRF + rate limit. `{email, password}` -> rotates session/CSRF, returns `{id, displayName, admin, leader}`. |
| `GET /api/auth/session` | Authenticated. Returns `{id, displayName, admin, leader}`. |
| `POST /api/auth/logout` | Authenticated + CSRF. Invalidates session -> `204`. |
| `POST /api/auth/recovery` | Public + CSRF + rate limit. `{email}` -> `202` (writes `.eml` to `.migration-work/mail` in `dev`/`test`). |
| `POST /api/auth/reset` | Public + CSRF + rate limit. `{token, password}` -> `204` (consumes token, increments `credential_version`). |
| `GET /api/profiles/me` | Authenticated. Returns `{profile, email}`. |
| `PUT /api/profiles/me` | Authenticated + CSRF. `{displayName, department, yearOfStudy, courses, interests}` -> `PublicProfile`. |
| `GET /api/profiles/{id}` | Authenticated. Returns peer `PublicProfile` (zero email/credential fields). |
| `GET /api/dashboard` | Authenticated. `announcementLimit` (1..20, default 4) -> `{joinedClubs, upcomingGroups, recentAnnouncements}`. |
| `GET /api/clubs` | Authenticated. `scope` (`active`,`joined`,`led`,`all`), `search`, `category`, `page`, `size` -> `Page<ClubView>`. |
| `GET /api/clubs/{id}` | Authenticated. Returns `ClubView` (`404` if missing or archived for non-member/non-admin). |
| `GET /api/clubs/{id}/leaders` | Authenticated (visible club). Returns `List<Person>`. |
| `POST /api/clubs/{id}/join` | Authenticated student + CSRF -> `{clubId, member, memberCount}`. |
| `POST /api/clubs/{id}/leave` | Authenticated student + CSRF -> `{clubId, member, memberCount}` (`409` if assigned leader). |
| `PUT /api/clubs/{id}/description` | Assigned club leader + CSRF. `{shortDescription, description}` -> `ClubView`. |
| `GET /api/clubs/{id}/announcements` | Club member or admin. `page`, `size` -> `Page<Notice>`. |
| `POST /api/clubs/{id}/announcements` | Assigned club leader of active club + CSRF. `{title, body}` -> `201` `Notice`. |
| `GET /api/announcements` | Authenticated. `page`, `size` -> `Page<Notice>` from active joined clubs. |
| `PUT /api/announcements/{id}` | Assigned club leader + CSRF. `{title, body}` -> `Notice`. |
| `DELETE /api/announcements/{id}` | Assigned club leader + CSRF. Permanently deletes unmoderated post -> `204`. |
| `GET /api/study-groups` | Authenticated. `scope` (`all`,`mine`), `state`, `search`, `topic`, `clubId`, `page`, `size` -> `Page<GroupView>`. |
| `GET /api/study-groups/{id}` | Authenticated -> `GroupView`. |
| `GET /api/study-groups/{id}/participants` | Participant, organizer, or admin -> `Page<Person>` (`403` for non-members; zero emails). |
| `POST /api/study-groups` | Authenticated student + CSRF. `{title, topic, description, meetingAt, location, capacity, clubId}` -> `201` `GroupView`. |
| `PUT /api/study-groups/{id}` | Organizer + CSRF -> `GroupView` under pessimistic row lock. |
| `POST /api/study-groups/{id}/join` | Eligible student + CSRF -> `GroupView` under `FOR UPDATE` row lock. |
| `POST /api/study-groups/{id}/leave` | Non-organizer participant + CSRF -> `GroupView`. |
| `POST /api/study-groups/{id}/cancel` | Organizer + CSRF -> `GroupView` (`CANCELLED`). |
| `DELETE /api/study-groups/{id}/participants/{studentId}` | Organizer + CSRF -> `204`. |
| `GET /api/admin/counts` | Admin only -> `Counts`. |
| `GET /api/admin/students` | Admin only -> `Page<Person>` (zero emails). |
| `GET /api/admin/clubs` | Admin only -> `Page<ClubView>`. |
| `POST /api/admin/clubs` | Admin + CSRF -> `201` `ClubView`. |
| `PUT /api/admin/clubs/{id}` | Admin + CSRF -> `ClubView`. |
| `POST /api/admin/clubs/{id}/{archive,restore}` | Admin + CSRF -> `ClubView`. |
| `POST /api/admin/clubs/{id}/leaders` | Admin + CSRF. `{studentId}` -> `List<Person>`. |
| `DELETE /api/admin/clubs/{id}/leaders/{studentId}` | Admin + CSRF -> `204`. |
| `GET /api/admin/announcements` | Admin only -> `Page<Notice>`. |
| `POST /api/admin/announcements/{id}/hide` | Admin + CSRF. `{reason}` -> hides post & logs audit entry. |
| `GET /api/admin/study-groups` | Admin only -> `Page<GroupView>`. |
| `POST /api/admin/study-groups/{id}/{cancel,archive}` | Admin + CSRF. `{reason}` -> moderates group & logs audit entry. |
| `GET /api/admin/moderation` | Admin only -> `List<ModerationEntryView>`. |

## Executed vs. unexecuted test results

- **Backend Java (`mvn clean verify` on Neon `ukh_demo_test`):**
  - **Executed & Passing:** **33 tests, 0 failures, 0 errors, 0 skipped** (`PersistenceRestartTest` 1, `TestDatabaseUrlTest` 7, `HomeControllerTest` 2, `IdentityIntegrationTest` 2, `PortalApiIntegrationTest` 3, `ClubTest` 3, `StudentProfileTest` 4, `StudentTest` 2, `AdminServiceTest` 4, `GroupServiceTest` 5).
  - **Schema cleanup check:** 6 schemas created during full suite, **0 remaining** in `ukh_demo_test`.
- **Frontend (`npm --prefix frontend run typecheck && npm --prefix frontend test && npm --prefix frontend run build`):**
  - **Executed & Passing:** TypeScript `tsc -b --noEmit` **0 errors**; Vitest **9/9 test files, 52/52 tests passing, 0 failed, 0 skipped**; Vite production build succeeded (`frontend/dist/`).
  - **Supabase grep check:** 0 operational references across `frontend/src`, `frontend/dist`, `frontend/package.json`, `frontend/package-lock.json`.
- **Unexecuted / Pending Verification:**
  - Live browser end-to-end tests against a running Spring Boot + `ukh_demo_test` isolated schema (`1280px` desktop and `375px` mobile viewports, DevTools network check).
  - Same-origin Spring Boot SPA deep-link routing tests (`SpaRoutingTest`) after retiring Thymeleaf `HomeController`.
  - GitHub Actions workflow execution (workflow file not yet updated with Node steps, and remote push is prohibited without user approval).

## Exact next implementation steps for resuming agent

1. **Verify Git & DB safety boundaries before starting:**
   ```bash
   cd /home/aland/Saaj-demo
   git status --short --branch
   git remote -v   # origin -> UG3-SDE/Saaj-demo.git, upstream push -> DISABLED
   ```
2. **Run live browser E2E verification against an isolated schema in `ukh_demo_test` (do NOT touch `ukh_demo`):**
   - Start Spring Boot bound to `127.0.0.1:8080` with `dev` profile settings and an isolated `test_<uuid>` schema on `UKH_TEST_DB_URL` (`verify-full` TLS, Flyway enabled on that temporary schema, and drop that `test_<uuid>` schema cleanly on stop!).
   - Start Vite (`npm --prefix frontend run dev` on `127.0.0.1:5173`) and verify end-to-end browser workflows:
     - Public 3D/photographic landing perspectives, Campus Overview modal, About disclaimer (`NFR-08`).
     - Registration -> auto-login -> `/account/edit` profile update -> `/account` owner email visible -> logout -> login -> refresh on `/dashboard` and nested routes.
     - Password recovery (`/forgot-password` -> read `.eml` link from `.migration-work/mail/` -> `/update-password#token=...` -> login with new password).
     - Second synthetic student account: verify `/profiles/{id}` hides email (`NFR-07`), club discovery/search/category filter/join/leave, study-group create/join/leave/organizer participant removal/roster privacy (`US-07..US-10`).
     - Promote one synthetic account to admin via SQL (`insert into administrators(user_id) values (?)`) in the temporary test schema: verify `/admin` counts, club create/edit/archive/restore, assign/remove club leader, leader `/leader` & club description/announcement CRUD, and admin direct moderation (`hide` announcement, `cancel`/`archive` study group, audit log).
     - Check `375px` mobile and `1280px` desktop viewports (no horizontal overflow, `NFR-09`), keyboard navigation (`Escape`, focus), reduced motion, and confirm zero Supabase requests in browser network traffic.
3. **Complete same-origin SPA serving & retire obsolete Thymeleaf pages (Section 11):**
   - Configure Maven (`pom.xml` `maven-resources-plugin` or frontend build copy) / Spring Boot static serving so `frontend/dist` is served at `/` with SPA forwarding (`SpaController` forwarding client routes like `/`, `/about`, `/login`, `/register`, `/forgot-password`, `/update-password`, `/dashboard`, `/account/**`, `/profiles/**`, `/clubs/**`, `/my-clubs`, `/study-groups/**`, `/my-study-groups`, `/leader`, `/admin`, `/access-denied` to `index.html`, while keeping `/api/**` strictly JSON).
   - Remove obsolete Thymeleaf templates (`src/main/resources/templates/`, `src/main/resources/static/css/styles.css`, `HomeController.java`, and `spring-boot-starter-thymeleaf` in `pom.xml`).
   - Replace `HomeControllerTest` with `SpaRoutingTest` (verifying SPA entry point, deep-link refresh on nested routes, static asset loading, and `/api/**` separation) and update lines 102–107 of `PersistenceRestartTest.java` so after restart it verifies both `GET /` (`200 OK` SPA shell) and authenticated `/api/clubs` containing `"Persistence club"` and `"UKH Movie Club"`.
   - Re-run `mvn clean verify` on `ukh_demo_test` and verify browser refresh on nested routes directly against `http://127.0.0.1:8080`.
4. **Update CI workflow, Fedora dev script, and documentation (Sections 15, 19, 20):**
   - Update `.github/workflows/automated-tests.yml` in `Saaj-demo` to add `actions/setup-node` (Node 24), `npm --prefix frontend ci`, `npm --prefix frontend run typecheck`, `npm --prefix frontend test`, and `npm --prefix frontend run build` before `mvn --batch-mode --no-transfer-progress verify`.
   - Add a credential-free Fedora helper script (e.g., `scripts/dev.sh`) and update `README.md`, `frontend/README.md`, and `frontend/docs/{ARCHITECTURE,PERMISSIONS,TESTING,DEMO_SCRIPT,KNOWN_LIMITATIONS}.md` (strictly keeping `frontend/docs/ATTRIBUTION.md` and `frontend/AI_USAGE.md`).
   - Document Phase 6 production-readiness plan (security audit, dependency scanning, load/concurrency testing, pool sizing, bundle splitting for the 522 kB main chunk warning, monitoring, backup/recovery, accessibility, P2/P3 traceability, two-week NFR-03 availability pilot) without executing Phase 6.
   - Update `MIGRATION_PROGRESS.md` and `PROGRESS.md`, commit Phase 5B locally (do NOT push), and present the exact `ukh_demo` development database initialization command for explicit user approval.


---

# Audited checkpoint (Claude Sonnet 5.5, 2026-12-06 ~21:15 +03:00)

This section was written after Gemini 4 Carbon (Medium) ran out of usage. Everything below was checked against the working tree, Git, surefire reports and a fresh frontend run. Where this section disagrees with text above it, **this section wins**.

## A. Verified state

| Item | Evidence |
|---|---|
| Branch / remotes | `feature/fullstack-migration`; `origin` fetch+push = `UG3-SDE/Saaj-demo.git`; `upstream` push = `DISABLED`. |
| Commits not on origin | `2e1774c`, `88db708`, `3bbcc5d`, `ea90deb` (+ the docs commit that contains this section). `origin/main` = `cd483e7`. **Nothing has been pushed.** |
| Working tree at audit start | Clean. No stashes. No running Maven/Java/Vite/Node processes. No background tasks. |
| Backend source since Phase 4 commit | `git diff 3bbcc5d HEAD -- src pom.xml .github` is empty, so the 33-test evidence applies to the committed backend. `.github/workflows/automated-tests.yml` is unchanged (still Java-only). |
| Java tests | `target/surefire-reports` (from the last `mvn clean verify`, 20:44–20:49): 33 run, 0 failures, 0 errors, 0 skipped. Per class: PersistenceRestartTest 1, TestDatabaseUrlTest 7, HomeControllerTest 2, IdentityIntegrationTest 2, PortalApiIntegrationTest 3, ClubTest 3, StudentProfileTest 4, StudentTest 2, AdminServiceTest 4, GroupServiceTest 5. **Not re-run during this audit** (needs the Neon test DB; the user stopped the session). |
| Earlier failed Java run | The first Phase 4 run had 2 failures in `PortalApiIntegrationTest` (JPA/JDBC flush ordering). Fixed by flushing in `ClubRepository`, `AdminService`, `GroupService` and removing `@Transactional` from controllers. The second run passed. |
| Frontend | Re-run at HEAD during this audit: `tsc -b --noEmit` clean; Vitest 9 files / 52 tests passed, 0 skipped. Production build passed at the time of Carbon's run (not re-run). |
| Build artefacts | Nothing tracked from `frontend/dist`, `*.tsbuildinfo`, `.migration-work`, or `.env*`. `.vscode/` is git-ignored (kept locally; it only contains a Java null-analysis editor setting). |

## B. Corrections to earlier claims

1. **"Zero Supabase references" is only true for operational code.** `frontend/src`, `frontend/dist`, `package.json` and `package-lock.json` are clean. Non-operational mentions remain in: `README.md`, `frontend/README.md`, `frontend/docs/{ARCHITECTURE,DEMO_SCRIPT,KNOWN_LIMITATIONS,REQUIREMENTS_TRACEABILITY,TESTING}.md`, `frontend/AI_USAGE.md` (legitimate history, keep), and a test that asserts the warning is absent. The operational docs still tell readers to configure Supabase and are now **wrong**; they must be rewritten (not just deleted) while keeping `frontend/docs/ATTRIBUTION.md` and the AI-use disclosure.
2. **The frontend tests do not exercise the real backend.** `api.auth.test.tsx` and the others mock `fetch` or library functions. The REST field names in `frontend/src/lib/{api,clubs,studyGroups,profile,admin}.ts` were cross-read against the Java records (`PortalReads`, controllers, `Student.PublicProfile`, `IdentityController.Session`) and appear to match, but **no request has ever travelled from the React client to Spring Boot.** Treat the contract as unverified until the first live E2E run.
3. **No browser verification of any kind has happened.** Landing/3D experience, responsive layouts (375 px / 1280 px), keyboard focus, reduced motion, and Supabase-free network traffic are all unexecuted. `AdminDashboard.tsx` was substantially rewritten and extended; its visual consistency with the existing design is unchecked.
4. **Returning-user behaviour (task Section 10) is not implemented.** Authenticated users who open `/` still see the landing page (only the nav button changes to "Dashboard"). There is no redirect or intro-skip. `CampusContext` has no auth awareness. This is an open requirement, not a regression.
5. **TLS observation not previously recorded.** A read-only probe showed `pg_stat_ssl.ssl = false` for the backend connection. Neon's proxy terminates TLS, so this is probably expected, and `sslmode=verify-full` is enforced client-side by pgJDBC (the connection would fail otherwise). This interpretation was **not independently confirmed**; do not claim server-side TLS evidence.
6. **Test-schema cleanup is only partly evidenced.** `CheckCleanup` confirmed "6 observed, 0 remaining" for the *second* Phase 4 run only. The first (failed) run's schemas, and any Phase 5 activity, were never checked. A final catalog scan was attempted at the end of this audit and **the user declined it**. Status: **unverified**. See section E for the exact read-only query to run.
7. **Error mapping is broader than ideal.** `ApiErrors` maps every `IllegalStateException` to 409, `NoSuchElementException` to 404, `IllegalArgumentException` to 400 and `SecurityException` to 403, echoing `getMessage()`. This is convenient for services but could leak an unexpected framework message (for example `orElseThrow()` in `IdentityController.session` would produce 404 "No value present"). The Phase 3 security review item "no sensitive information in error responses" is **not fully closed**. Consider dedicated domain exception types.
8. **Command hygiene note.** One schema-cleanup command contained a typo (`unset ... -u UKH_DB_PASSWORD`). That command (`CheckCleanup`) only reads `UKH_TEST_DB_*` through `TestDatabase.verifiedUrl`, which rejects anything other than the direct `ukh_demo_test` URL, so `ukh_demo` was never reachable from it. No command in this effort targeted `UKH_DB_*`. Commands that read `~/.config/saaj-demo/db.env` needed the sandbox bypass because the sandbox cannot see that path.

## C. What Carbon implemented (verified by reading source and Git)

**Commit `3bbcc5d` (Phase 4, backend).**
- New: `api/{PortalReads,ClubController,AnnouncementController,StudyGroupController,DashboardController,AdminController}`, `service/AnnouncementService`, `db/migration/V4__portal_fields_and_indexes.sql` (short description, group title/description, announcement author/updated_at, 8 indexes; no `deleted` column), `PortalApiIntegrationTest` (3 tests incl. 5-way concurrent HTTP seat claim).
- Changed: `Club` (JPA-safe equals/hashCode, SUBSELECT fetch, short description), `Group` (public `setId` removed, title/description, MAX_CAPACITY 100), `Announcement` (author, updated_at, trimming, length limits), `GroupRepository` (SQL search/count), `UserRepository.existsStudentById`, `ParticipantRepository.isParticipant`, `ClubService`/`MembershipService`/`GroupService`/`AdminService` (student-existence checks, portal methods, flushes), `ApiErrors`, `IdentitySecurity` (problem+json 401/403), `HomeController` (uses `countUpcomingGroups`), `TestDatabase`/`DatabaseTest`/`TestDatabaseUrlTest`/`ClubTest`/`AdminServiceTest`/`GroupServiceTest`.
- Decisions: leader delete of an unmoderated announcement is a permanent delete; moderated announcements are audit-locked (409); no club-roster endpoint (US-11 stays deferred).

**Commit `ea90deb` (Phase 5A, frontend).**
- New: `frontend/src/lib/api.ts` (same-origin cookies, lazy CSRF fetch, ProblemDetail parsing, AbortSignal, 401 listener, no write replay), `frontend/src/lib/admin.ts`, `frontend/tests/api.auth.test.tsx`.
- Rewritten to call `/api/**`: `auth.tsx`, `authContext.ts`, `schemas.ts` (limits aligned to Java), `time.ts` (Baghdad +03:00 anchoring helpers), `profile.ts`, `useProfile.ts`, `clubs.ts`, `useClubs.ts`, `studyGroups.ts`, `useStudyGroups.ts`, `CampusNav.tsx`, `AuthPages.tsx`, `Account.tsx`, `EditProfile.tsx` (department is now a free-text/demo list string, years 1–6), `ClubDetail.tsx`, `CreateStudyGroup.tsx`, `StudyGroupDetail.tsx`, `Dashboard.tsx`, `AdminDashboard.tsx` (club edit, leader revoke, hide/cancel/archive with reason, audit log).
- Removed: `@supabase/supabase-js`, `src/lib/supabase.ts`, `.env.example`, `frontend/supabase/**`, `tests/rls.{profiles,clubs,studyGroups}.test.ts`.
- Added Vite `/api` proxy (dev 127.0.0.1:5173, preview 4173 → 127.0.0.1:8080).

## D. Unfinished work and open decisions

**Not started or incomplete (in priority order):**
1. First live E2E: Spring Boot + isolated `test_<uuid>` schema in `ukh_demo_test` + Vite, then browser checks at 375 px and 1280 px (registration, login, refresh, logout, recovery via `.migration-work/mail/`, profile edit, peer privacy, clubs, announcements, groups, dashboard, leader, admin, zero Supabase requests, reduced motion, keyboard). **There is no ready harness for this**: `TestDatabase` is test-scope and package-private. Suggested approach: a test-scope launcher (for example `src/test/java/.../E2eServer`) that creates an owned schema, starts the app on `127.0.0.1:8080` with `dev`+`test` settings, and drops the schema on shutdown, so `ukh_demo` is never involved.
2. Same-origin serving: Spring serving `frontend/dist` with SPA fallback for client routes and `/api/**` kept JSON-only; then retire Thymeleaf (`HomeController`, `templates/`, `static/css/styles.css`, `spring-boot-starter-thymeleaf`), replace `HomeControllerTest` with a SPA-routing test, and update `PersistenceRestartTest` lines ~102–107 (they assert the Thymeleaf homepage body). Do not remove Thymeleaf before the React path is verified in a browser.
3. Returning authenticated users should reach the dashboard without replaying the landing intro (see B4).
4. Written RLS→Java coverage mapping for the 43 deleted hosted tests. The deleted suites are only partially replaced by `PortalApiIntegrationTest`/`IdentityIntegrationTest`; no mapping document exists. Known behavioural differences from the Supabase policies to decide explicitly: Supabase let administrators publish announcements and create groups linked to any club; Java currently allows only assigned leaders / club members. `remove_club_member` (admin-only) has no Java equivalent (acceptable under the US-11 deferral).
5. Rewrite stale docs (B1): `README.md` (still describes Thymeleaf, Supabase suites, "later phases"), `frontend/README.md`, `frontend/docs/*`.
6. Update `.github/workflows/automated-tests.yml` (Node 24, `npm ci`, typecheck, test, build; keep Java 21 + PostgreSQL 18; no Neon secrets). Not executed anywhere.
7. Credential-free Fedora dev script (for example `scripts/dev.sh`) that never runs migrations on `ukh_demo` silently.
8. Close B7 (error mapping) and consider Phase 6 notes already listed in section 6 of `PROGRESS.md`.
9. Present the exact `ukh_demo` initialization operation for approval. **Not yet requested; do not run without approval.**

**Known limitations:** list screens request at most 100 items (clubs, groups, admin lists) with no paging UI; main JS chunk is ~522 kB (Phase 6); rate limiting and sessions are single-instance; recovery mail is a local file sink only.

**Requirements still open from the task:** typed-client component tests exist but no browser tests; no `ukh_demo` initialization; no CI execution; no accessibility run.

## E. Incomplete database operations and temporary schemas

- `ukh_demo`: **never accessed or migrated.** Pending approval.
- `ukh_demo_test`: only temporary `test_<32 hex>` schemas were created, each dropped by the test harness. Observed clean at the earlier read-only probe (`public` only) and after the second Phase 4 run (6 observed / 0 remaining). **Not re-verified after the final runs.**
- Nothing is in a half-applied state: V4 was applied only inside temporary schemas, never to a persistent schema.
- To confirm cleanliness when allowed, run a **read-only** connection through `TestDatabase.verifiedUrl(...)` and execute: `select nspname from pg_namespace where nspname like 'test\_%'` (expect zero rows) and `select count(*) from information_schema.tables where table_schema='public'` (expect 0). Drop only schemas matching `^test_[0-9a-f]{32}$` that you can positively tie to a run you started.

## F. Reproduction commands

```bash
cd /home/aland/Saaj-demo
git status --short --branch; git remote -v        # upstream push must say DISABLED
# Frontend (no DB needed)
npm --prefix frontend ci --no-audit --no-fund
npm --prefix frontend run typecheck && npm --prefix frontend test && npm --prefix frontend run build
# Backend (touches ukh_demo_test only; load env in the same shell, never print it)
source ~/.config/saaj-demo/db.env
env -u UKH_DB_URL -u UKH_DB_USER -u UKH_DB_PASSWORD mvn -B -ntp clean verify
```
The prior runs used `-o -Dmaven.repo.local="$PWD/.migration-work/m2"` (populated offline cache).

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
