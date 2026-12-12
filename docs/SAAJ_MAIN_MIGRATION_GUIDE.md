# UKH Connect — Master Integration Guide for `UG3-SDE/SAAJ`

> **Migration Status:** **ON HOLD — Awaiting completion of the official SAAJ backend and explicit migration authorization.**
>
> This document is the authoritative architectural agreement, governance reference, and future integration playbook for combining the **`UG3-SDE/Saaj-demo`** frontend and additive features with the official **`UG3-SDE/SAAJ`** backend once the official backend completes its remaining development phases and migration is explicitly authorized.
>
> **Companion Feature Guides:**
> - Timetable & Smart Study Group Planner: `docs/SCHEDULES_MIGRATION_GUIDE.md`
> - My Day & Unified Academic Calendar: `docs/ACADEMIC_CALENDAR_MIGRATION_GUIDE.md`

---

## 1. Current Restrictions (Active While On Hold)

The official `UG3-SDE/SAAJ` backend must finish its remaining project phases before frontend integration begins. Until migration is explicitly authorized by the project owner:

- Do **not** begin migration or create integration branches.
- Do **not** modify frontend or backend source code for migration purposes.
- Do **not** change API contracts, authentication, or database migrations.
- Do **not** install dependencies, create an integration environment, or run database operations against `SAAJ`.
- Do **not** modify the official `UG3-SDE/SAAJ` repository in any way.
- Do **not** commit, push, or merge migration changes without explicit approval.

---

## 2. Repository Ownership & Architectural Agreement

| Repository | Role | Authoritative Scope |
| --- | --- | --- |
| **`https://github.com/UG3-SDE/Saaj-demo`** | **Source Frontend & Additive Features** | Complete React/TypeScript frontend, frosted glass design system, responsive optimization, and additive features not already built in `SAAJ` |
| **`https://github.com/UG3-SDE/SAAJ`** | **Authoritative Backend & Final Repository** | Official domain models, business logic, authentication/authorization, services, repositories, database history, and final integrated application |

The final UKH Connect application in `UG3-SDE/SAAJ` will consist of:
1. The complete `SAAJ-demo` React/TypeScript frontend.
2. The official `SAAJ` backend.
3. Selectively integrated additional functionality from `SAAJ-demo` that is not already implemented in `SAAJ`.
4. Compatible REST APIs and minimal additive database extensions.

### A. Frontend Ownership (`SAAJ-demo` Is Authoritative)
During future migration, preserve:
- Complete React and TypeScript frontend (`frontend/src/`).
- All pages and components.
- Frosted glass design system (`.glass-*`, `.board-panel`, mobile blur caps, `@supports` fallbacks).
- Typography, colors, animations, and campus visual assets.
- Mobile, tablet, and desktop responsive optimization (320px–1920px, touch targets, mobile calendar views).
- Navigation and routing behavior (`CampusNav`, mobile bottom nav, React Router).
- Shared components and portal-based modal architecture (`ModalPortal`, focus trapping, scroll lock).
- All existing user-facing functionality.
- Frontend automated tests (`frontend/tests/`).
- PWA functionality (`manifest.webmanifest`, icons, network-only `sw.js`).

**Prohibited:** Do not redesign the UI or replace React with Thymeleaf.

### B. Backend Ownership (`SAAJ` Is Authoritative)
During future migration, preserve:
- Existing domain models.
- Business logic and validation rules.
- Authentication and authorization architecture.
- Services and repositories.
- Database records and applied Flyway migration history.
- Transaction management and concurrency protections.
- Project coding standards and teammates' contributions.
- Existing automated tests.

**Prohibited:** Do not replace the official `SAAJ` backend with the `SAAJ-demo` backend, and do not restructure `SAAJ-demo`'s backend solely to mirror `SAAJ`.

### C. Selective Additional Features
When migration begins, inspect the latest completed `SAAJ` backend first and selectively integrate only the functionality that `SAAJ` does not already provide — avoiding duplicate implementations:
- University-wide lecture timetable.
- Personal timetable preferences and section pinning.
- Free Rooms Finder.
- Smart Study Group Planner.
- My Day.
- Academic Calendar.
- Quick Search.
- Notifications.
- Club creation proposals.
- PWA support.

Transfer only the additional backend components, endpoints, database fields, and services genuinely required to support missing functionality.

---

## 3. Conflict Resolution Policy

Whenever a conflict arises during future integration:

1. **`SAAJ-demo` is authoritative** for frontend appearance, design, and user-facing functionality.
2. **`SAAJ` is authoritative** for existing backend functionality and business rules.
3. **Adapt the integration boundary** (REST controllers, DTO adapters, frontend API clients) rather than replacing entire implementations.
4. **Extend the official backend only where functionality is genuinely missing.**
5. **Preserve existing database history and records** — never edit previously applied Flyway migrations.
6. **Escalate architectural conflicts** that require team decisions rather than making unilateral structural replacements.

> **Governance Rule:** A successful compilation or passing build does **not** constitute a successful migration if these ownership and conflict-resolution principles have been violated.

---

## 4. Authorized Future Migration Procedure

When explicitly authorized to begin integration, follow these 14 steps in order:

1. Inspect the latest versions of both `UG3-SDE/Saaj-demo` and `UG3-SDE/SAAJ`.
2. Record the exact commit SHAs of both repositories before making any changes.
3. Compare frontend API requirements against the completed official `SAAJ` backend.
4. Identify incompatible endpoints, DTOs, service method signatures, and database fields.
5. Preserve official `SAAJ` backend business rules, domain models, and tests.
6. Adapt REST controllers and frontend API clients at the integration boundary where necessary.
7. Introduce minimal additive backend extensions only for functionality genuinely missing in `SAAJ`.
8. Reconcile database migrations cleanly without altering previously applied Flyway migrations.
9. Resolve React SPA and Thymeleaf routing conflicts systematically.
10. Preserve existing authentication, session, CSRF, and authorization guarantees.
11. Configure the frontend Vite build and Maven static-resource packaging process.
12. Perform all integration work in an isolated branch created from `SAAJ` `main`.
13. Run comprehensive backend, frontend, PostgreSQL, concurrency, and multi-viewport browser regression tests.
14. Obtain team review and explicit approval before merging into `SAAJ` `main`.

> **Mandatory Revalidation Rule:** All historical compatibility findings recorded in Section 10 below reflect an earlier point-in-time read-only snapshot. They **must be revalidated** against the latest repositories when migration begins. Never assume service signatures, database schemas, routing, or authentication implementations have remained unchanged.

---

## 5. `SAAJ-demo` Feature Inventory (Reference Baseline)

| # | Feature | Frontend Routes / Entry | Backend Endpoints | Demo DB Migrations |
| --- | --- | --- | --- | --- |
| 1 | **Lecture Timetable & My Courses** | `/schedules` (Browse, My Courses) | `GET /api/schedules/meta`, `GET /api/schedules`, `GET/PUT/DELETE /api/schedules/preferences` | `V5`, `V6` |
| 2 | **Smart Study Group Planner** | Modal on `/schedules`, `/dashboard`, `/calendar` | Reuses `POST /api/study-groups`, `GET /api/schedules` | None |
| 3 | **Empty Classroom Finder (Free Rooms)** | `/schedules?tab=rooms` | `GET /api/schedules/rooms/free` | Reuses `V5`, `V6` |
| 4 | **My Day Dashboard Experience** | `/dashboard` | Reuses `/api/schedules/*`, `/api/study-groups?scope=mine` | None |
| 5 | **Unified Academic Calendar** | `/calendar` (Day/Week/Month/Agenda + `.ics`) | Reuses `/api/schedules/*`, `/api/study-groups?scope=mine` + `SpaController` `"/calendar"` | None |
| 6 | **Global Quick Search (`Ctrl+K`)** | `CampusNav` button + `Ctrl+K` shortcut | Reuses `/api/schedules?search=...&size=8`, `/api/study-groups?search=...&size=8`, `/api/clubs` | None |
| 7 | **Activity Notification Center** | `NotificationsBell` in `CampusNav` | Reuses `GET /api/dashboard` (browser-local read state) | None |
| 8 | **Club Creation Proposals (US-11)** | `/clubs` (Propose modal) & `/admin` (Review queue) | `POST /api/club-requests`, `GET /api/club-requests/mine`, `GET /api/admin/club-requests`, `POST /api/admin/club-requests/{id}/approve\|reject` | `V7`, `V8` |
| 9 | **PWA Installability** | `manifest.webmanifest`, `sw.js`, icons | Static assets in `frontend/public/` | None |
| 10 | **Frosted Glass Theme & Responsive UI** | Portal-wide CSS tokens (`index.css`, `Layout.tsx`, `ModalPortal.tsx`) | None | None |

---

## 6. Modular Frontend Assets in `SAAJ-demo`

### Core Libraries (`frontend/src/lib/`)
- `frontend/src/lib/schedules/{types,api,preferences,conflicts,freeSlots,ics,rooms,index}.ts`
- `frontend/src/lib/academic-calendar/{types,dates,adapters,conflicts,events,export,useAcademicCalendarData,index}.ts`
- `frontend/src/lib/clubRequests.ts`
- `frontend/src/lib/useBodyScrollLock.ts` (shared modal background scroll-lock hook)

### UI Components (`frontend/src/components/`)
- `frontend/src/components/schedules/{PlanStudyGroupModal,TodaysLecturesCard,FreeRoomsPanel}.tsx`
- `frontend/src/components/academic-calendar/{MyDay,NextActivityCard,DailyTimeline,CalendarToolbar,CalendarGrid,CalendarAgenda,EventDetailsModal}.tsx`
- `frontend/src/components/ModalPortal.tsx` (shared document-root portal + focus trap / scroll lock escaping `backdrop-filter` containing blocks)
- `frontend/src/components/QuickSearchModal.tsx`
- `frontend/src/components/NotificationsBell.tsx`
- `frontend/src/components/ProposeClubModal.tsx`

### Pages & Public Assets
- `frontend/src/pages/Schedules.tsx`
- `frontend/src/pages/AcademicCalendar.tsx`
- `frontend/public/manifest.webmanifest`
- `frontend/public/sw.js` (strictly network-only; never caches `/api/**` or private data)
- `frontend/public/ukh-app-icon.svg`, `frontend/public/ukh-icon-192.png`, `frontend/public/ukh-icon-512.png`

### Shared Application Integration Points

| Shared File | Integration Summary |
| --- | --- |
| `frontend/src/App.tsx` | Lazy-loaded protected routes for `/schedules` and `/calendar` |
| `frontend/src/components/CampusNav.tsx` | Primary links (`Calendar`, `Timetable`), `Ctrl+K` trigger (`QuickSearchModal`), `NotificationsBell`, responsive mobile bottom bar |
| `frontend/src/components/Layout.tsx` | Full-bleed hero layout for `/dashboard` and `/calendar`; `.glass-surface` shell for inner pages |
| `frontend/src/pages/Dashboard.tsx` | Time-appropriate `Asia/Baghdad` greeting + `<MyDay />` |
| `frontend/src/pages/Clubs.tsx` | "Propose a Club" button opening `ProposeClubModal` |
| `frontend/src/pages/AdminDashboard.tsx` | Pending Club Proposals review panel (approve/reject with reason & reviewer audit trail) + mobile club cards |
| `frontend/src/lib/studyGroups.ts` | Added `listMyStudyGroups(signal)` (`scope=mine`) and `searchStudyGroups(search, limit, signal)` |
| `frontend/src/index.css` | Frosted glass tokens (`.glass-surface`, `.glass-surface-subtle`, `.glass-dark-card`, `.board-panel`), mobile 14px blur cap, `@supports` fallbacks |
| `frontend/index.html` & `frontend/src/main.tsx` | `viewport-fit=cover`, manifest link, icon links, production-only `/sw.js` registration |
| `src/main/java/edu/ukh/connect/controller/SpaController.java` | SPA forwards including `"/schedules"` and `"/calendar"` |
| `src/main/resources/application.properties` | Official UKH AY26–27 Semester I dates (`2026-09-27`..`2026-12-24`) & verified holidays |

---

## 7. Additive Backend API Contracts & Service Dependencies (Reference)

> **Revalidation Note:** Verify whether any of these endpoints or capabilities have been added to `SAAJ` before porting them, and adapt authentication principal extraction to `SAAJ`'s authoritative mechanism.

### Timetable & Free Rooms (`ScheduleController`, `ScheduleReads`, `SchedulePreferenceService`)
- `GET /api/schedules/meta` → `{ termLabel, term, days, departments, totalSessions }`
- `GET /api/schedules?mine=&department=&level=&major=&day=&search=&page=0&size=200` → `{ items, hasMore }`
- `GET /api/schedules/rooms/free?day=&time=` → `{ day, time, termLabel, todayDate, inActiveTerm, holidayToday, freeCount, occupiedCount, buildings, rooms }`
- `GET / PUT / DELETE /api/schedules/preferences` → account-scoped cohort + pinned lecture session IDs

### Club Proposals (`ClubRequestController`, `ClubRequestService`)
- `POST /api/club-requests` (`201 Created`, student-only — `403 Forbidden` for non-student accounts) — authenticated student submits `{ name, category, shortDescription, description }`
- `GET /api/club-requests/mine` (`200 OK`, student-only — `403 Forbidden` for non-student accounts) — authenticated student's own proposals
- `GET /api/admin/club-requests` (`200 OK`, admin only) — all proposals (pending first), including `reviewedBy` and `reviewerName`
- `POST /api/admin/club-requests/{id}/approve` (`200 OK`, admin only) — acquires `FOR UPDATE OF r` row lock, re-validates duplicate active club name, creates club via `AdminService.createClub`, atomically enrolls & assigns founding student leader via `AdminService.assignClubLeader`, atomically transitions `PENDING → APPROVED`
- `POST /api/admin/club-requests/{id}/reject` (`200 OK`, admin only) — acquires `FOR UPDATE OF r` row lock, requires non-blank `reason`, atomically transitions `PENDING → REJECTED`
- **Service Dependencies:** Reuses `AdminService.verifyAdmin`, `AdminService.createClub`, and `AdminService.assignClubLeader` without duplicating governance rules.

---

## 8. Demo Database Migrations & Flyway Reconciliation Rules

| Demo Migration | Purpose | Table Dependencies |
| --- | --- | --- |
| `V5__lecture_schedules.sql` | `lecture_sessions` table + 868 UKH AY26–27 S1 sessions + indexes | None (standalone) |
| `V6__timetable_terms_and_preferences.sql` | `academic_terms`, `student_timetable_preferences`, `student_timetable_pinned_sessions` | `accounts(user_id)`, `lecture_sessions(id)` |
| `V7__club_creation_requests.sql` | `club_creation_requests` table + status/requester indexes | `accounts(user_id)`, `clubs(club_id)` |
| `V8__club_request_concurrency_guards.sql` | Partial unique indexes for pending proposal names, active club names, and `created_club_id` | `club_creation_requests`, `clubs` |

### Standing Flyway Reconciliation Rules
1. **Never edit already-applied migrations** in `UG3-SDE/SAAJ`.
2. At migration time, inspect `src/main/resources/db/migration/` in `SAAJ` to determine the highest applied `V<N>` version and all existing columns/indexes.
3. Renumber only the needed additive migrations sequentially to `V<N+1>...` while preserving dependency order (`lecture_sessions` → `terms_and_preferences` → `club_creation_requests` → `club_request_concurrency_guards`).
4. Verify foreign-key targets (`accounts(user_id)` vs `students(user_id)`, `clubs(club_id)`) and guard any shared column additions with `ADD COLUMN IF NOT EXISTS` after checking `SAAJ`'s latest schema.
5. Before adding unique active club name constraints (`uq_active_club_name`), verify no duplicates exist in `SAAJ`:
   ```sql
   select lower(trim(name)) as normalized_name, count(*)
   from clubs
   where archived = false
   group by lower(trim(name))
   having count(*) > 1;
   ```

---

## 9. Dependency Inventory

- **Zero new Maven dependencies** introduced by the additive features beyond Spring Boot 3.4.5, Spring Security, Spring Data JPA, Flyway, and PostgreSQL JDBC.
- **Zero new npm runtime dependencies** introduced beyond React, React Router, TypeScript, Tailwind CSS, Framer Motion, Lucide icons, Zod, and Vite.
- **Zero Supabase dependencies** anywhere in the runtime application.

---

## 10. Historical Compatibility Audit Snapshot (Must Be Revalidated Before Migration)

> **Historical Snapshot Warning:** The findings below were captured during a read-only inspection of `UG3-SDE/SAAJ` at `origin/main` **`be1bc4f`** (and team branch `feature/club-web-authenticated` **`8e49748`**). Because `SAAJ` is still under active development, **every item in this section must be re-audited against the latest `SAAJ` `main` commit before migration starts.**

### A. Authentication Architecture Divergence (Historical Snapshot)
- **Demo (`Saaj-demo`):** Uses `IdentityService`, `BCryptPasswordEncoder`, `SessionIdentity`, and `IdentitySecurity` (`spring-boot-starter-security`) with server-side HTTP-only session cookies, CSRF rotation, and single-use recovery tokens.
- **Main (`SAAJ` at `be1bc4f`):** Introduced `AuthenticationService` and `PasswordHasher` (PBKDF2) placed at repository root `/service/` (outside `src/main/java/edu/ukh/connect/service/`) plus `src/main/java/edu/ukh/connect/security/AuthenticatedAccountResolver.java`. `pom.xml` included `spring-security-core` rather than `spring-boot-starter-security`.
- **Revalidation Required:** Check where `SAAJ`'s final authentication classes live, what session/CSRF/password-hashing strategy the team finalized, and adapt the React API client and REST controllers to `SAAJ`'s authoritative authentication layer without overwriting it.

### B. Database Migration Collisions Observed at `be1bc4f` (Historical Snapshot)
At `be1bc4f`, `SAAJ` `origin/main` contained:
- `V1__campus_schema.sql`
- `V2__add_study_group_description.sql` (`alter table study_groups add column description text not null default '';`)
- `V3__retain_announcement_moderation_history.sql` (`moderation_records.historical_announcement_id` + `on delete set null`)

Observed collisions with `Saaj-demo` at that point:
1. Demo `V4__portal_fields_and_indexes.sql` also added `study_groups.description` → must be reconciled against `SAAJ`'s final schema rather than copied verbatim.
2. Demo `V3__account_recovery.sql` collided numerically with `SAAJ` `V3__retain_announcement_moderation_history.sql`.
3. **Revalidation Required:** Inspect all `V1..V<N>` migrations present in `SAAJ` `main` when migration is authorized.

### C. Backend Services Observed at `be1bc4f` (Historical Snapshot)
- Both repositories shared `AdminService`, `ClubService`, `GroupService`, and `AnnouncementService` under `edu.ukh.connect.service`.
- `SAAJ` main additionally included `DashboardService`, `MembershipService`, and `StudentService`.
- **Revalidation Required:** Re-check all method signatures, return types, exceptions, and transaction boundaries in `SAAJ`'s completed services before writing REST adapter controllers.

### D. Routing Transition Observed at `be1bc4f` (Historical Snapshot)
- `SAAJ` main served server-rendered Thymeleaf views via `HomeController`, `ClubController`, and `AdminController` (overlapping `/`, `/clubs`, `/admin`).
- **Revalidation Required:** Confirm which Thymeleaf routes remain when migration starts, then retire or separate overlapping view routes cleanly while keeping `/api/**` strictly JSON and preserving React Router SPA forwarding.

### E. Runtime & Dependencies Observed at `be1bc4f` (Historical Snapshot)
- Both repositories targeted **Java 21**, **Spring Boot 3.4.5**, **Spring Data JPA**, **Flyway**, and **PostgreSQL** (`16` in `SAAJ`, `18` in `Saaj-demo`; all additive SQL uses standard PostgreSQL syntax).
- **Revalidation Required:** Compare `pom.xml` versions and dependencies in both repos at migration start.

### F. Operational & Production Readiness Notes
- **Email Delivery:** The demo recovery sink (`.migration-work/mail/`) is strictly for local development and is **not** a production email delivery mechanism. Production requires an authenticated SMTP / transactional email provider and UKH email verification / SSO alignment.
- **Reverse Proxy & Rate Limiting:** Production deployments behind Nginx / Cloudflare / load balancers must configure `server.forward-headers-strategy=framework` and trusted proxy ranges so IP-based rate limiting evaluates real client IPs.
- **Browser-Local Notifications:** `NotificationsBell` tracks read IDs in `localStorage` keyed by `userId` (activity feed, not real-time cross-device push).
- **Safe Semester Rollover Procedure:**
  1. Never edit applied Flyway migrations.
  2. Insert a new `academic_terms` row (e.g., `AY26-27-S2-V01`) with `active = true` and mark the prior term `active = false`.
  3. Update `ukh.timetable.term-start-date`, `ukh.timetable.term-end-date`, and `ukh.timetable.holidays` in `application.properties` (or env vars) using verified official UKH ARO dates.
  4. Version-scope `lecture_sessions` for the new semester; `SchedulePreferenceService` automatically flags changed sections as `outdated`.

---

## 11. Recommended Selective Integration Order (Post-Authorization)

Once migration is explicitly authorized and latest commits have been audited, integrate in dependency-safe vertical stages on an isolated branch from `SAAJ` `main`:

1. **Stage 0 — Frontend Shell & Auth/API Boundary Alignment:** Package `frontend/` build into Spring Boot static resources, align REST adapters with `SAAJ`'s authoritative services and authentication, and resolve Thymeleaf/SPA route overlaps.
2. **Stage 1 — Lecture Timetable & Free Rooms:** Additive schedule migrations + `ScheduleReads`, `SchedulePreferenceService`, `ScheduleController` + `Schedules.tsx`, `FreeRoomsPanel.tsx`, `PlanStudyGroupModal.tsx`.
3. **Stage 2 — My Day & Unified Academic Calendar:** `frontend/src/lib/academic-calendar/*`, `frontend/src/components/academic-calendar/*`, `AcademicCalendar.tsx`, `SpaController` `"/calendar"`, `Dashboard.tsx`, `CampusNav.tsx`.
4. **Stage 3 — Quick Search, Notifications Bell & PWA:** `QuickSearchModal.tsx`, `NotificationsBell.tsx`, bounded study-group search/personal endpoints, `manifest.webmanifest`, `sw.js`, icons.
5. **Stage 4 — US-11 Club Creation Proposals (if not already built in `SAAJ`):** Additive proposal migrations + `ClubRequestService`, `ClubRequestController` + `ProposeClubModal.tsx`, `Clubs.tsx`, `AdminDashboard.tsx`.
6. **Stage 5 — Frosted Glass Theme & Responsive Polish Verification:** `index.css`, `Layout.tsx`, `ModalPortal.tsx`, and full multi-viewport regression checks.

---

## 12. Regression Testing & Verification Checklist (Post-Authorization)

Before requesting team review or merging any integration branch into `UG3-SDE/SAAJ`:

- [ ] Revalidate exact `Saaj-demo` and `SAAJ` commit SHAs and confirm zero unauthorized edits to existing backend business logic or applied Flyway migrations.
- [ ] `npm --prefix frontend run typecheck` (0 TypeScript errors)
- [ ] `npm --prefix frontend test` (all Vitest unit & component suites passing; demo baseline: 17 files, 105 tests)
- [ ] `npm --prefix frontend run build` (clean production bundle, 0 chunk warnings)
- [ ] `mvn clean verify` against an isolated PostgreSQL test schema (all official `SAAJ` backend tests plus additive schedule/proposal/concurrency tests passing; demo baseline: 50 tests)
- [ ] `BROWSER_PACKAGED=1 mvn -Dtest=BrowserIT test` across mobile, tablet, and desktop viewports (320px–1440px, portrait/landscape, modal portal & focus-trap checks, zero 5xx responses, zero Supabase requests)
- [ ] Verify PWA manifest (`192x192` + `512x512` icons) and confirm `/sw.js` bypasses `/api/**`, non-GET, and cross-origin requests.
- [ ] Obtain team approval before merging into `UG3-SDE/SAAJ` `main`.
