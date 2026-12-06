# UKH Connect migration handoff

**Checkpoint:** Phases 1–4 are complete. Phases 1 and 2 are merged into `Saaj-demo` `main`. Phase 3 (`88db708`) and Phase 4 are committed locally and verified against isolated schemas on Neon PostgreSQL 18.7 (`ukh_demo_test`). Phase 5 (React integration and operational Supabase removal) is next. Phase 6 remains pending and gated on user approval.

## Repository isolation and Git state

- Work exclusively in `/home/aland/Saaj-demo`. Current branch is `feature/fullstack-migration`.
- The only permitted GitHub repository for migration work is `https://github.com/UG3-SDE/Saaj-demo.git`. Verify every effective fetch and push URL for `origin`. The `upstream` push URL must remain `DISABLED`. Fetch from `origin` only.
- Never modify the original `UG3-SDE/SAAJ` repository or `/home/aland/SAAJ`. This includes files, index, Git history, refs, settings, permissions, workflows, issues and pull requests. Never modify `/home/aland/loxoshi` or its remote.
- Preserve original commits, authorship, attribution, licensing and AI-use disclosures. Keep the Loxoshi subtree import and SAAJ contribution ancestry intact. Do not rewrite history to remove historical Supabase references.
- All work remains local. Any future push requires explicit user approval. No force pushes, branch deletions, merge into main, or production deployment are authorized.
- Never access production or inherited databases. The test database is `ukh_demo_test`. Obtain explicit user approval before applying any migration to `ukh_demo`. Use synthetic accounts and local mail only.

| Ref or commit | Meaning |
|---|---|
| Phase 4 commit (see `git log -1`) | Completes Phase 4 REST APIs, V4 Flyway migration, database/entity correctness fixes, and 33-test verification gate. |
| `88db708bb0b1db527f8db35671657a6f9289ab2c` | Phase 3 identity, sessions, recovery, and private student profiles, with PR #59 attribution. |
| `2e1774c` | Imports the exact PR #63 US-02 test file with its original author, sinaahmad045. Source commit `43e90b581b2c158d0f7642a76954b685faa77479`. |
| `cd483e77d504bdb3022b9cc64754a35e4978acf4` | Fetched demo `origin/main` at handoff. Demo PR #77 merged Phases 1 and 2. |
| `2cd5747`, `6403142`, `f44e470` | Phase 2 PostgreSQL verification, original PR #62 integration, and non-squashed Loxoshi import. |
| `685394d`, `d3a3650`, `b736c18` | Preserved original SAAJ baseline, JenyarS's PR #62 persistence contribution, and original Loxoshi frontend head. |

## Approved migration plan and status

The P2 requirements, P3 backlog, and team coding standard govern behavior. Built on Spring Boot 3.4.5, Java 21, React and PostgreSQL 18. Internal Java `Long` IDs are preserved and serialized as decimal strings at the JSON boundary.

| Phase | Approved scope and acceptance gate | Checkpoint |
|---|---|---|
| 1. Baselines and history | Keep both original histories, import committed Loxoshi under `frontend/`, retain all notices, scan for secrets, verify Java and frontend, capture visual baselines. | Complete and merged in demo PR #77. |
| 2. PostgreSQL persistence | Merge PR #62, keep Java 21, verify Flyway and Hibernate on PostgreSQL 18, use direct verified TLS, run isolated schema tests, verify restart persistence and atomic seat claims. | Complete and merged. Development schema migration still requires approval. |
| 3. Identity and student profiles | Adapt PR #59 rules and #63 tests. Registration, login, session restoration, logout, BCrypt, recovery, CSRF, session fixation protection, throttling, peer/self profile views. | Complete and committed locally (`88db708`). |
| 4. REST workflows & DB refinements | Expose approved club, announcement, study-group, dashboard, and admin operations. Resolve inherited DB/entity correctness issues, add V4 schema/indexes, verify 33 Java tests on PostgreSQL 18.7. | Complete and verified locally (33/33 tests passing, 0 residual test schemas). |
| 5. React integration | Replace all operational Supabase integration, preserve UI and animation behavior, add typed same-origin API client, wire every visible action, serve built SPA, verify browser E2E, add frontend CI. | Next phase (in progress). |
| 6. Production readiness | Document deployment, configuration, recovery, monitoring, security/vulnerability/accessibility audits, load testing, and P2/P3 traceability. | Pending (document only after Phase 5; do not execute Phase 6 without approval). |

US-11 (ordinary club roster and member removal by a leader) remains deferred. US-10 group organizer participant removal is implemented. US-14 is direct administrator moderation without a student reporting queue. Real-time chat, file uploads, and gamification remain out of scope.

## Resolved Phase 4 technical and database decisions

1. **Entity & database correctness fixes:**
   - Removed publicly mutable `Group.setId(Long)` on database-generated `@Id` (`GenerationType.IDENTITY`); verified all JPA entities expose zero public ID setters (`ClubTest.generatedEntityIdentifiersHaveNoPublicSetters`).
   - Replaced `Club.equals()` / `Club.hashCode()` with JPA-safe identity equality (`clubId != null && clubId.equals(other.getClubId())`) and stable `Club.class.hashCode()`, preventing distinct transient `Club` entities from colliding in sets.
   - Added `@Fetch(FetchMode.SUBSELECT)` on `Club.leaderIds` and `Club.memberIds` to eliminate eager collection N+1 queries while preserving `FetchType.EAGER` compatibility outside transactions.
   - Replaced `GroupService.searchGroups` in-memory `getAllGroups()` filtering and N+1 `participants.count()` calls with indexed SQL queries (`GroupRepository.searchActive` and `countUpcomingOpen`).
   - Added `UserRepository.existsStudentById` checks across `ClubService.joinClub`, `MembershipService.joinClub`, `AdminService.assignClubLeader`, `GroupService.createGroup`, and `GroupService.joinGroup` so nonexistent student IDs fail with controlled `IllegalArgumentException` validation errors while preserving PostgreSQL foreign keys.
   - Hardened `TestDatabase` and `DatabaseTest` with `OWNED_SCHEMAS` tracking (`^test_[0-9a-f]{32}$`), idempotent `close()`, and a JVM shutdown hook so only positively owned test schemas are dropped and zero schemas leak on context failure.
2. **Announcement deletion vs. moderation semantics (`US-06` vs. `US-14`):**
   - Ordinary unmoderated announcements deleted by an assigned club leader via `DELETE /api/announcements/{id}` are **permanently deleted** from `announcements` (`US-06 AC2`), avoiding any vestigial `deleted` boolean column.
   - Announcements hidden by direct admin moderation (`POST /api/admin/announcements/{id}/hide`) record a persistent audit entry in `moderation_records`, disappear immediately from club and dashboard feeds, and are locked (`409 Conflict`) against subsequent leader edits or deletions so the audit log remains intact.
3. **JPA-to-JDBC consistency:**
   - Service mutations flush dirty Hibernate state (`database.flush()` / `groups.flush()`) inside `@Transactional` service methods, and REST controllers invoke `@Transactional` services before projecting response DTOs via `PortalReads` (`JdbcTemplate`).
4. **Local administrator bootstrap (no self-escalation):**
   - Registration and profile endpoints strictly reject role/admin fields (`spring.jackson.deserialization.fail-on-unknown-properties=true`). To authorize a synthetic local administrator account after registration, insert its `user_id` into `administrators`:
     ```sql
     insert into administrators(user_id)
     select user_id from accounts where lower(email) = lower('admin@example.test')
     on conflict do nothing;
     ```

## Implemented HTTP API contract

All `/api/**` endpoints except `GET /api/auth/csrf` and `POST /api/auth/{register,login,recovery,reset}` require an authenticated server-side session (`401` if unauthenticated). All state-changing endpoints (`POST`, `PUT`, `DELETE`) require a valid `X-CSRF-TOKEN` header (`403` if missing/invalid). Identifiers are decimal strings in JSON and `Long` internally. Timestamps use `OffsetDateTime` in `Asia/Baghdad` (`+03:00`). Errors return RFC 9457 `ProblemDetail` JSON (`application/problem+json`).

| Method and path | Authorization & behavior |
|---|---|
| `GET /`, `GET /about` | Public Thymeleaf routes (`HomeController`); to be superseded by SPA static serving once Phase 5 parity is verified. |
| `GET /api/auth/csrf` | Public. Returns `{token, headerName, parameterName}`. |
| `POST /api/auth/register` | Public + CSRF + rate limit. Body `{email, password, displayName}` -> `201`, `400`, or `409`. |
| `POST /api/auth/login` | Public + CSRF + rate limit. Body `{email, password}` -> rotates session & CSRF, returns `{id, displayName, admin, leader}`. |
| `GET /api/auth/session` | Authenticated. Returns `{id, displayName, admin, leader}`. |
| `POST /api/auth/logout` | Authenticated + CSRF. Invalidates server session -> `204`. |
| `POST /api/auth/recovery` | Public + CSRF + rate limit. Body `{email}` -> `202` (writes `.eml` reset link to `.migration-work/mail` in `dev`/`test`). |
| `POST /api/auth/reset` | Public + CSRF + rate limit. Body `{token, password}` -> consumes single-use token, increments `credential_version` -> `204`. |
| `GET /api/profiles/me` | Authenticated. Returns `{profile, email}`. |
| `PUT /api/profiles/me` | Authenticated + CSRF. Body `{displayName, department, yearOfStudy, courses, interests}` -> returns updated `PublicProfile`. |
| `GET /api/profiles/{id}` | Authenticated. Returns `PublicProfile` (`id`, `displayName`, `department`, `yearOfStudy`, `courses`, `interests`; zero email/credential fields). |
| `GET /api/dashboard` | Authenticated. Query `announcementLimit` (1..20, default 4). Returns `{joinedClubs, upcomingGroups, recentAnnouncements}`. |
| `GET /api/clubs` | Authenticated. Query `scope` (`active`, `joined`, `led`, `all`), `search`, `category`, `page` (>=0), `size` (1..100) -> `Page<ClubView>`. |
| `GET /api/clubs/{id}` | Authenticated. Returns `ClubView` (`404` if missing or archived for non-member/non-admin). |
| `GET /api/clubs/{id}/leaders` | Authenticated (visible club). Returns `List<Person>`. |
| `POST /api/clubs/{id}/join` | Authenticated student + CSRF. Joins active club -> `{clubId, member, memberCount}` (`409` on duplicate or archived). |
| `POST /api/clubs/{id}/leave` | Authenticated student + CSRF. Leaves club -> `{clubId, member, memberCount}` (`409` if assigned leader or non-member). |
| `PUT /api/clubs/{id}/description` | Assigned club leader + CSRF. Body `{shortDescription, description}` -> updated `ClubView` (`403` if not leader, `409` if archived). |
| `GET /api/clubs/{id}/announcements` | Club member or admin. Query `page`, `size` -> `Page<Notice>` (`403` for non-members). |
| `POST /api/clubs/{id}/announcements` | Assigned club leader of active club + CSRF. Body `{title, body}` -> `201` `Notice`. |
| `GET /api/announcements` | Authenticated. Query `page`, `size` -> `Page<Notice>` from active joined clubs. |
| `PUT /api/announcements/{id}` | Assigned club leader + CSRF. Body `{title, body}` -> updated `Notice` (`409` if moderated/archived). |
| `DELETE /api/announcements/{id}` | Assigned club leader + CSRF. Permanently deletes unmoderated announcement -> `204`. |
| `GET /api/study-groups` | Authenticated. Query `scope` (`all`, `mine`), `state` (`all`, `upcoming`, `available`, `full`, `past`, `cancelled`), `search`, `topic`, `clubId` (`independent` or ID), `page`, `size` -> `Page<GroupView>`. |
| `GET /api/study-groups/{id}` | Authenticated. Returns `GroupView` (`404` if missing or archived for non-admin). |
| `GET /api/study-groups/{id}/participants` | Group participant, organizer, or admin. Query `page`, `size` -> `Page<Person>` (`403` for non-members; zero emails). |
| `POST /api/study-groups` | Authenticated student + CSRF. Body `{title, topic, description, meetingAt, location, capacity, clubId}` -> `201` `GroupView` (organizer occupies seat 1). |
| `PUT /api/study-groups/{id}` | Group organizer + CSRF. Body `{title, topic, description, meetingAt, location, capacity}` -> updated `GroupView` under row lock. |
| `POST /api/study-groups/{id}/join` | Eligible student + CSRF. Claims seat under `FOR UPDATE` row lock -> `GroupView` (`403` if missing linked-club membership, `409` if full/duplicate/cancelled/past). |
| `POST /api/study-groups/{id}/leave` | Non-organizer participant + CSRF. Releases seat -> `GroupView` (`409` if organizer). |
| `POST /api/study-groups/{id}/cancel` | Group organizer + CSRF. Marks active group `CANCELLED` -> `GroupView`. |
| `DELETE /api/study-groups/{id}/participants/{studentId}` | Group organizer + CSRF. Removes ordinary participant under row lock -> `204`. |
| `GET /api/admin/counts` | Admin only. Returns `{totalStudents, activeClubs, archivedClubs, scheduledStudyGroups, totalAnnouncements}`. |
| `GET /api/admin/students` | Admin only. Query `search`, `page`, `size` -> `Page<Person>` (no emails). |
| `GET /api/admin/clubs` | Admin only. Query `search`, `category`, `page`, `size` -> `Page<ClubView>` (includes archived). |
| `POST /api/admin/clubs` | Admin + CSRF. Body `{name, category, shortDescription, description}` -> `201` `ClubView`. |
| `PUT /api/admin/clubs/{id}` | Admin + CSRF. Body `{name, category, shortDescription, description}` -> `ClubView`. |
| `POST /api/admin/clubs/{id}/archive` | Admin + CSRF. Archives active club -> `ClubView`. |
| `POST /api/admin/clubs/{id}/restore` | Admin + CSRF. Restores archived club -> `ClubView`. |
| `POST /api/admin/clubs/{id}/leaders` | Admin + CSRF. Body `{studentId}` -> assigns member+leader, returns `List<Person>`. |
| `DELETE /api/admin/clubs/{id}/leaders/{studentId}` | Admin + CSRF. Revokes leadership -> `204`. |
| `GET /api/admin/announcements` | Admin only. Query `page`, `size` -> `Page<Notice>` across clubs. |
| `POST /api/admin/announcements/{id}/hide` | Admin + CSRF. Body `{reason}` -> hides announcement & logs audit record. |
| `GET /api/admin/study-groups` | Admin only. Query `state`, `search`, `page`, `size` -> `Page<GroupView>`. |
| `POST /api/admin/study-groups/{id}/cancel` | Admin + CSRF. Body `{reason}` -> cancels group & logs audit record. |
| `POST /api/admin/study-groups/{id}/archive` | Admin + CSRF. Body `{reason}` -> archives group & logs audit record. |
| `GET /api/admin/moderation` | Admin only. Returns `List<ModerationEntryView>`. |

## Executed Phase 4 verification results

- Command:
  ```bash
  source ~/.config/saaj-demo/db.env
  unset UKH_DB_URL UKH_DB_USER UKH_DB_PASSWORD
  mvn -B -ntp -o -Dmaven.repo.local="$PWD/.migration-work/m2" clean verify
  ```
- Result: **33 tests run, 0 failures, 0 errors, 0 skipped** across 10 test classes on Neon PostgreSQL 18.7 (`ukh_demo_test` with `sslmode=verify-full`).
- Flyway validated and migrated 5 migrations (`V1`, `V1.1`, `V2`, `V3`, `V4`) cleanly in every isolated `test_<uuid>` schema, and Hibernate `ddl-auto=validate` succeeded.
- Post-run catalog verification (`CheckCleanup`) confirmed **6 observed run schemas, 0 remaining** in `ukh_demo_test`.

## Exact next steps (Phase 5)

1. Implement centralized TypeScript REST client (`frontend/src/lib/api.ts`) with cookie credentials, CSRF token acquisition/retry-on-rotation, ProblemDetail error extraction, and session expiration handling.
2. Remove `@supabase/supabase-js` from `frontend/package.json` and `package-lock.json`, delete `frontend/src/lib/supabase.ts`, `frontend/.env.example`, `frontend/supabase/`, and obsolete hosted `frontend/tests/rls.*.test.ts` files (whose security assertions are now enforced and tested in `PortalApiIntegrationTest` and `IdentityIntegrationTest`).
3. Rewire `auth.tsx`, `authContext.ts`, `schemas.ts`, `profile.ts`, `useProfile.ts`, `clubs.ts`, `useClubs.ts`, `studyGroups.ts`, `useStudyGroups.ts`, `CampusNav.tsx`, `AuthPages.tsx`, `Account.tsx`, `EditProfile.tsx`, `StudentProfile.tsx`, `Clubs.tsx`, `ClubDetail.tsx`, `Dashboard.tsx`, and `AdminDashboard.tsx` (adding leader revocation and direct moderation UI controls for US-13/US-14) while preserving the exact Loxoshi visual design and 3D/photographic campus experience.
4. Configure Vite `/api` proxy for local dev and Spring Boot SPA static asset & deep-link routing (`SpaController` / static build integration), updating `HomeControllerTest` / SPA route tests once parity is verified.
5. Update frontend Vitest tests, verify clean `npm ci`, `npm run typecheck`, `npm test`, `npm run build`, and run live browser E2E verification across desktop (`1280px`) and mobile (`375px`) against `ukh_demo_test` confirming zero Supabase network traffic.
6. Update `.github/workflows/automated-tests.yml`, add a credential-free local Fedora dev script, prepare Phase 6 documentation, update `README.md`, `MIGRATION_PROGRESS.md`, and `PROGRESS.md`, commit Phase 5 locally, and present the `ukh_demo` initialization command for explicit user approval.
