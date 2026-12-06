# UKH Connect — Full-Stack Migration Progress Tracker

## 1. Project Overview

- **Objective:** Deliver a cohesive, database-backed campus clubs and course study groups web platform for the University of Kurdistan Hewlêr (UKH) using the preserved Loxoshi React UI on top of the Team SAAJ Spring Boot 3 / Java 21 domain backend and Neon PostgreSQL 18, completely eliminating operational Supabase dependencies.
- **Current Technology Stack:**
  - **Backend:** Java 21 (Temurin 21.0.13.1), Maven 3.9.11, Spring Boot 3.4.5, Spring Security (server-side HTTP sessions + CSRF), Spring Data JPA / Hibernate 6.6.13.Final, JdbcTemplate, Flyway 11.19.1, pgJDBC 42.7.5.
  - **Database:** Neon PostgreSQL 18.7 (`ukh_demo_test` for isolated schema verification; `ukh_demo` gated on explicit user approval) over direct verified TLS (`sslmode=verify-full`).
  - **Frontend:** React 19, TypeScript, Vite 8, Tailwind CSS 4, Framer Motion, React Router 7, Zod, Vitest, React Testing Library.
- **Overall Implementation Status:** Phases 1–4 complete and verified; Phase 5 next; Phase 6 pending (prepare documentation only after Phase 5).
- **Current Development Checkpoint:**
  - **Repository:** `/home/aland/Saaj-demo` (`origin` -> `https://github.com/UG3-SDE/Saaj-demo.git`, `upstream` push `DISABLED`).
  - **Branch:** `feature/fullstack-migration`.
  - **Milestone:** Phase 4 backend REST APIs, V4 Flyway migration, and database correctness refinements verified with **33/33 passing Java tests** and **0 residual test schemas**.

---

## 2. Migration Phase Tracker

| Phase | Scope | Status | Gate / Milestone Notes |
|---|---|---|---|
| **Phase 1** | Repository integration & visual/test baselines | Completed | Merged into `Saaj-demo` `main` via PR #77 (`cd483e7`). Preserves SAAJ and Loxoshi Git histories and attributions. |
| **Phase 2** | PostgreSQL 18 persistence & concurrency | Completed | Merged into `Saaj-demo` `main` (`cd483e7`). Flyway V1/V1.1/V2, Hibernate schema validation, row-locked seat allocation, isolated schema tests. |
| **Phase 3** | Authentication, sessions, recovery & profiles | Completed | Committed locally at `88db708`. Server-side sessions, CSRF, BCrypt, rate limiting, single-use SHA-256 reset tokens, private/peer student profiles. |
| **Phase 4** | REST APIs, DB refinements & backend workflows | Completed | V4 migration, DB/entity fixes, full REST API contract (`ClubController`, `AnnouncementController`, `StudyGroupController`, `DashboardController`, `AdminController`), and 33 passing Java tests verified on PostgreSQL 18.7. |
| **Phase 5** | React integration & operational Supabase removal | In Progress | Replace `@supabase/supabase-js` with typed REST client, proxy/SPA serving, frontend tests, browser E2E, and CI updates. |
| **Phase 6** | Production readiness planning (do not execute yet) | Pending | Prepare security, load-testing, deployment, monitoring, backup, accessibility, and NFR-03 pilot readiness documentation after Phase 5. |

### Phase Checkboxes

- [x] Phase 1 — Repository integration
- [x] Phase 2 — PostgreSQL persistence
- [x] Phase 3 — Authentication and profiles
- [x] Phase 4 — REST APIs and database correctness refinements
- [ ] Phase 5 — React integration and complete Supabase removal
- [ ] Phase 6 — Production readiness documentation (preparation only; execution requires separate approval)

---

## 3. Feature Tracker

### Authentication
- [x] Backend registration (`POST /api/auth/register`) with BCrypt hashing and duplicate email rejection (`409`)
- [x] Backend login (`POST /api/auth/login`) with session ID rotation and CSRF reset
- [x] Session restoration (`GET /api/auth/session`) with role hints and credential-version revocation check
- [x] Logout (`POST /api/auth/logout`) with server-side session invalidation
- [x] Password recovery (`POST /api/auth/recovery`, `POST /api/auth/reset`) with SHA-256 hashed single-use 20-minute tokens and local `.migration-work/mail/` sink
- [ ] Frontend AuthPages (`Login`, `Register`, `ForgotPassword`, `UpdatePassword`) and `CampusNav` logout wired to Spring Boot

### Student Profiles
- [x] Self profile read (`GET /api/profiles/me`) with private account email
- [x] Peer profile read (`GET /api/profiles/{id}`) hiding email and credentials (US-02, NFR-07)
- [x] Transactional profile update (`PUT /api/profiles/me`) with course/interest validation and defensive copies
- [ ] Frontend `Account`, `EditProfile`, and `StudentProfile` wired to Spring Boot REST APIs and server validation rules

### Clubs
- [x] Domain model and `ClubService` for active club discovery, join/leave, leader leave block (US-04 AC4), and leader edits
- [x] `Club.restore()` and `AdminService.restoreClub()`
- [x] `shortDescription` support in `Club`, `ClubService`, `AdminService`, and `V4` migration
- [x] Student existence validation before joining a club or assigning leadership
- [x] Stable `Club.equals()` / `Club.hashCode()` for transient JPA entities and `@Fetch(FetchMode.SUBSELECT)` collection fetching
- [x] Club REST endpoints (`GET /api/clubs`, `GET /api/clubs/{id}`, `GET /api/clubs/{id}/leaders`, `POST /api/clubs/{id}/join`, `POST /api/clubs/{id}/leave`, `PUT /api/clubs/{id}/description`)
- [ ] Frontend `Clubs`, `ClubDetail`, `MyClubs` wired to REST APIs (keeping US-11 deferred)

### Announcements
- [x] `Announcement` entity, `AnnouncementRepository`, and V2 club/recency index
- [x] Moderation hiding via `moderation_records`
- [x] Author and update timestamps (`author_id`, `updated_at`) in `Announcement` and `V4`
- [x] Announcement REST endpoints (`GET /api/clubs/{id}/announcements`, `POST /api/clubs/{id}/announcements`, `GET /api/announcements`, `PUT /api/announcements/{id}`, `DELETE /api/announcements/{id}` permanent delete for unmoderated posts)
- [ ] Frontend club announcements and dashboard announcement feed wired to REST APIs

### Study Groups
- [x] `Group` entity and `GroupService` with pessimistic row locking (`FOR UPDATE`) for final-seat concurrency (US-08 AC2, NFR-02)
- [x] `GroupService.removeParticipant()` / `removePortalParticipant()` under seat lock (US-10 AC4)
- [x] Removed mutable `public void setId(Long)` on `Group`
- [x] Student existence validation before group creation and joining
- [x] Replaced in-memory `getAllGroups()` filtering and N+1 participant counts in `GroupService.searchGroups` with indexed SQL filtering
- [x] Persisted `title` and `description` on `study_groups` with Asia/Baghdad `+03:00` timestamp handling
- [x] Study group REST endpoints (`GET /api/study-groups`, `GET /api/study-groups/{id}`, `GET /api/study-groups/{id}/participants`, `POST /api/study-groups`, `PUT /api/study-groups/{id}`, `POST /api/study-groups/{id}/{join,leave,cancel}`, `DELETE /api/study-groups/{id}/participants/{studentId}`)
- [ ] Frontend `StudyGroups`, `StudyGroupDetail`, `CreateStudyGroup`, `MyStudyGroups` wired to REST APIs

### Dashboards
- [x] Personalized student dashboard REST endpoint (`GET /api/dashboard`) returning joined clubs, upcoming personal study groups, and recent visible announcements
- [ ] Frontend `Dashboard` and `LeaderDashboard` wired to Spring Boot REST APIs

### Administration
- [x] `AdminService` governance (create/edit/archive/restore club, assign/remove leader) and direct moderation (hide announcement, cancel/archive group) with audit log
- [x] Admin REST endpoints (`/api/admin/{counts,students,clubs,announcements,study-groups,moderation}` and moderation/leadership actions)
- [ ] Frontend `AdminDashboard` wired to REST APIs, including leader revocation and direct announcement/group moderation controls (US-13, US-14)

### Frontend Integration
- [ ] Centralized typed REST client (`api.ts`) with cookie credentials, CSRF token management, ProblemDetail error parsing, and 401 handling
- [ ] Complete removal of `@supabase/supabase-js`, `src/lib/supabase.ts`, Supabase env vars/warnings, `frontend/supabase/`, and hosted `rls.*.test.ts` suites
- [ ] Preservation of 3D/photographic campus landing experience, animations, responsive layouts, and reduced-motion fallbacks

### Database
- [x] Flyway `V1`, `V1.1`, `V2`, `V3`, and `V4__portal_fields_and_indexes.sql` verified on Neon PostgreSQL 18.7
- [x] Hardened `TestDatabase` / `DatabaseTest` temporary schema tracking (`OWNED_SCHEMAS` + shutdown hook); verified 6 schemas created and 0 remaining after full suite
- [ ] Present `ukh_demo` development database initialization plan for explicit user approval (do not run without approval)

### Security
- [x] Server-side HTTP sessions (`HttpOnly`, `SameSite=Lax`, `Secure` outside `dev`), session fixation protection, CSRF token enforcement
- [x] Per-IP rate limiting on auth endpoints and non-enumerating password recovery
- [x] End-to-end backend authorization tests (`PortalApiIntegrationTest` + `IdentityIntegrationTest`) covering all role boundaries, CSRF, spoofing rejection, email/roster privacy, and 5-way concurrent HTTP seat claims

### Testing
- [x] Backend Java verification suite: **33 tests passing, 0 failures, 0 errors, 0 skipped** (`mvn clean verify` on Neon `ukh_demo_test`)
- [ ] Phase 5 frontend Vitest suite (replacing hosted Supabase RLS skips with updated REST unit/component tests)
- [ ] Browser-based end-to-end verification across desktop (`1280px`) and mobile (`375px`) viewports with zero Supabase network requests

### Deployment & Local Experience
- [ ] Vite `/api` proxy for local development + Spring Boot static SPA serving & deep-link routing for same-origin builds
- [ ] Reusable credential-free Fedora development helper script and updated `README.md`
- [ ] Updated `.github/workflows/automated-tests.yml` running both Java 21 + PostgreSQL 18 and Node/npm frontend checks
- [ ] Phase 6 production readiness specification documented (awaiting approval before execution)

---

## 4. Verification Dashboard

| Verification Area | Current Recorded Status | Evidence / Notes |
|---|---|---|
| **Toolchain** | Verified | Temurin Java `21.0.13.1`, Maven `3.9.11`, Node `v24.22.3`, npm `11.19.1`. |
| **Backend Tests (Java)** | **33 passed, 0 failed, 0 skipped** | `PersistenceRestartTest` (1), `TestDatabaseUrlTest` (7), `HomeControllerTest` (2), `IdentityIntegrationTest` (2), `PortalApiIntegrationTest` (3), `ClubTest` (3), `StudentProfileTest` (4), `StudentTest` (2), `AdminServiceTest` (4), `GroupServiceTest` (5). |
| **Frontend Tests (Vitest)** | 45 passed, 43 skipped (pre-Phase 5 baseline) | To be updated in Phase 5 after removing `@supabase/supabase-js` and `rls.*.test.ts`. |
| **REST Integration Tests** | **Passing** | `IdentityIntegrationTest` + `PortalApiIntegrationTest` exercise auth, profiles, clubs, announcements, study groups, dashboard, admin moderation, privacy, and 5-thread HTTP seat contention. |
| **Browser End-to-End Tests** | Pending (Phase 5) | Will execute against Spring Boot + `ukh_demo_test` isolated schema across `1280px` and `375px`. |
| **Database Verification** | **Passing** (`ukh_demo_test`) | PostgreSQL `18.7`, direct verified TLS (`verify-full`), Flyway V1–V4 + Hibernate `validate` clean, 6 run schemas created & 0 remaining. `ukh_demo` untouched. |
| **Build Status** | Backend JAR packaged (`target/ukh-connect-0.1.0-SNAPSHOT.jar`) | Integrated frontend+backend production build pending Phase 5. |
| **GitHub Actions CI** | Local workflow file inspected; frontend steps pending Phase 5 | Not executed on GitHub Actions (no remote push authorized). |

---

## 5. Development History

| Date | Reference | Summary |
|---|---|---|
| 2026-12-06 | `f44e470` | Imported Loxoshi React frontend under `frontend/` with preserved commit history and attributions. |
| 2026-12-06 | `6403142`, `2cd5747`, `cd483e7` | Integrated SAAJ PR #62 PostgreSQL persistence, verified isolated Neon PostgreSQL 18.7 schemas and concurrency, merged Phases 1–2 into `Saaj-demo` `main`. |
| 2026-12-06 | `2e1774c`, `88db708` | Imported PR #63 profile tests and implemented Phase 3 Spring Security sessions, BCrypt credentials, password recovery, and private/peer student profiles (26 Java tests passing). |
| 2026-12-06 | Phase 4 milestone | Resolved Section 6 database/entity issues, finalized `V4__portal_fields_and_indexes.sql`, implemented Phase 4 REST controllers & services, and verified 33/33 Java tests with zero residual test schemas on `ukh_demo_test`. |

---

## 6. Remaining Work

### Current Blockers & Known Issues
- Frontend still imports `@supabase/supabase-js` and displays the missing Supabase configuration warning until Phase 5 replaces the client layer.
- `ukh_demo` development database initialization remains gated on explicit user approval after Phase 5 verification completes.

### Technical Debt & Operational Limitations
- In-memory `AuthenticationLimits` rate limiter and `HttpSession` storage are single-instance; multi-instance horizontal scaling and reverse-proxy client IP forwarding belong to Phase 6 production readiness.
- Password recovery writes `.eml` files to `.migration-work/mail/` in `dev`/`test`; production SMTP delivery belongs to Phase 6.

### Deferred Requirements
- **US-11:** Club leader viewing full club member list and removing ordinary club members.
- **US-14 student reporting queue:** Student-submitted report workflow (direct admin moderation is implemented).
- **W-01, W-02, W-03:** Real-time chat, file uploads, and gamification.

### Pending Approvals
- **Development database (`ukh_demo`) migration/initialization** (will be presented with exact command after Phase 5 verification).
- **GitHub remote push** (not requested or performed).
- **Phase 6 execution** (will be documented only).

### Next Recommended Actions (Phase 5)
1. Build centralized typed API client (`frontend/src/lib/api.ts`) and remove `@supabase/supabase-js` + `frontend/supabase/` + `rls.*.test.ts`.
2. Connect all React auth, profile, club, announcement, study-group, dashboard, leader, and admin pages to Spring Boot `/api/**`.
3. Configure Vite `/api` proxy + Spring Boot SPA serving, update Vitest suites, run browser E2E verification across desktop and mobile viewports, update `.github/workflows/automated-tests.yml` and local Fedora startup script, and commit Phase 5 locally.
