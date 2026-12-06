# UKH Connect migration handoff

**Checkpoint:** Phase 4 is complete, verified (33/33 Java tests passing on Neon PostgreSQL 18.7), and committed locally (`3bbcc5d`). Phase 5A (React REST client, complete operational Supabase removal, Vite `/api` proxy, and Vitest suite update) is complete, verified (**52/52 frontend tests passing, 0 skips**, clean `tsc -b` + `vite build`, zero operational Supabase references), and committed locally as the latest `HEAD` on `feature/fullstack-migration`. Phase 5B (live browser E2E against `ukh_demo_test`, Spring Boot same-origin SPA static/deep-link serving + Thymeleaf retirement, CI workflow update, local Fedora dev script, and `README.md` update) and Phase 6 documentation preparation remain.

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
| Latest `HEAD` (Phase 5A commit — see `git log -1`) | Replaces all operational Supabase usage in `frontend/` with typed Spring Boot REST client (`api.ts`), configures Vite `/api` proxy, updates Vitest suites (52/52 passing, 0 skipped), and updates handoff/progress docs. |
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
