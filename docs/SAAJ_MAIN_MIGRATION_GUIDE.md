# UKH Connect — Master Integration Guide for `UG3-SDE/SAAJ`

This is the master integration and migration reference for porting the verified full-stack demo features from **`UG3-SDE/Saaj-demo`** into the official university team repository **`UG3-SDE/SAAJ`** selectively, safely, and with minimal merge conflicts.

> **Repository Roles & Integration Boundary:**
> - **`UG3-SDE/SAAJ` (`main`)** is the **authoritative backend** repository. Do not replace its core services, authentication, or domain models with demo-specific implementations.
> - **`UG3-SDE/Saaj-demo`** is the **independently functional, stable source of the polished React frontend** and additive campus features not yet present in `SAAJ` main. Do not restructure `Saaj-demo`'s backend solely to mirror `SAAJ` main.
> - **Integration approach:** Port the modular React frontend (`frontend/src/`) plus only the **minimum additive backend extensions** (`ScheduleController`/`ScheduleReads`/`SchedulePreferenceService`, `ClubRequestController`/`ClubRequestService`, and SPA route forwarding) adapted to `SAAJ` main's authoritative services and authentication layer.
>
> **Companion Feature Guides:**
> - Timetable & Smart Study Group Planner: `docs/SCHEDULES_MIGRATION_GUIDE.md`
> - My Day & Unified Academic Calendar: `docs/ACADEMIC_CALENDAR_MIGRATION_GUIDE.md`

---

## 1. Complete Feature Inventory

| # | Feature | Frontend Routes / Entry | Backend Endpoints | DB Migrations |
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
| 10 | **Frosted Glass Theme** | Portal-wide CSS tokens (`index.css`, `Layout.tsx`) | None | None |

---

## 2. Newly Introduced Frontend Files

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
- `frontend/public/sw.js` (strictly network-only, never caches `/api/**` or private data)
- `frontend/public/ukh-app-icon.svg`, `frontend/public/ukh-icon-192.png`, `frontend/public/ukh-icon-512.png`

---

## 3. Shared Application Integration Points

Only a small set of shared files connect these modular features into the app shell:

| Shared File | Modification Summary |
| --- | --- |
| `frontend/src/App.tsx` | Lazy-loaded protected routes for `/schedules` and `/calendar` |
| `frontend/src/components/CampusNav.tsx` | Primary links (`Calendar`, `Timetable`), `Ctrl+K` trigger (`QuickSearchModal`), `NotificationsBell` |
| `frontend/src/components/Layout.tsx` | Full-bleed hero layout for `/dashboard` and `/calendar`; `.glass-surface` shell for inner pages |
| `frontend/src/pages/Dashboard.tsx` | Time-appropriate `Asia/Baghdad` greeting + `<MyDay />` |
| `frontend/src/pages/Clubs.tsx` | "Propose a Club" button opening `ProposeClubModal` |
| `frontend/src/pages/AdminDashboard.tsx` | Pending Club Proposals review panel (approve/reject with reason & reviewer audit trail) |
| `frontend/src/lib/studyGroups.ts` | Added `listMyStudyGroups(signal)` (`scope=mine`) and `searchStudyGroups(search, limit, signal)` |
| `frontend/src/index.css` | Added `.glass-surface`, `.glass-surface-subtle`, `.glass-dark-card`, frosted `.board-panel` |
| `frontend/index.html` & `frontend/src/main.tsx` | Manifest link, icon links, production-only `/sw.js` registration |
| `src/main/java/edu/ukh/connect/controller/SpaController.java` | Added `"/schedules"` and `"/calendar"` SPA forwards |
| `src/main/resources/application.properties` | Verified official UKH AY26–27 Semester I dates (`2026-09-27`..`2026-12-24`) & holidays |

---

## 4. Backend API Contracts & Service Dependencies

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

## 5. Database Migrations & Flyway Version Collision Handling

| Demo Migration | Purpose | Table Dependencies |
| --- | --- | --- |
| `V5__lecture_schedules.sql` | `lecture_sessions` table + 868 UKH AY26–27 S1 sessions + indexes | None (standalone) |
| `V6__timetable_terms_and_preferences.sql` | `academic_terms`, `student_timetable_preferences`, `student_timetable_pinned_sessions` | `accounts(user_id)`, `lecture_sessions(id)` |
| `V7__club_creation_requests.sql` | `club_creation_requests` table + status/requester indexes | `accounts(user_id)`, `clubs(club_id)` |
| `V8__club_request_concurrency_guards.sql` | Partial unique indexes for pending proposal names, active club names, and `created_club_id` | `club_creation_requests`, `clubs` |

### Handling Flyway Version Collisions in `UG3-SDE/SAAJ`
1. **Never edit already-applied migrations** in `SAAJ`.
2. Inspect `src/main/resources/db/migration/` in `SAAJ` to find the highest existing `V<N>` version.
3. Renumber `V5`–`V8` sequentially to `V<N+1>`–`V<N+4>` at integration time (preserving their relative order: `lecture_sessions` → `terms_and_preferences` → `club_creation_requests` → `club_request_concurrency_guards`).
4. Verify table/column names (`accounts(user_id)` vs `students(user_id)`, `clubs(club_id)`) match `SAAJ`'s schema before running migrations against an isolated test schema.

---

## 6. Dependency Inventory

- **Zero new Maven dependencies** introduced beyond `SAAJ`'s existing Spring Boot 3.4.5, Spring Security, Spring Data JPA, Flyway, and PostgreSQL JDBC stack.
- **Zero new npm runtime dependencies** introduced beyond React, React Router, TypeScript, Tailwind CSS, Lucide icons, Zod, and Vite.
- **Zero Supabase dependencies** anywhere in the runtime application.

---

## 7. Main Repository Compatibility Audit (Read-Only)

**Audited `UG3-SDE/SAAJ` commits:** `origin/main` at **`be1bc4f`** (and local team branch `feature/club-web-authenticated` at **`8e49748`**).

### A. Authentication Architecture Divergence
- **Demo (`Saaj-demo`):** Uses `IdentityService`, `BCryptPasswordEncoder`, `SessionIdentity`, and `IdentitySecurity` (`spring-boot-starter-security`) with server-side HTTP-only session cookies, CSRF rotation, and single-use recovery tokens.
- **Main (`SAAJ`):** Introduces `AuthenticationService` and `PasswordHasher` (PBKDF2) currently placed at repository root `/service/` (outside `src/main/java/edu/ukh/connect/service/`) plus `src/main/java/edu/ukh/connect/security/AuthenticatedAccountResolver.java`. `pom.xml` currently includes `spring-security-core` rather than `spring-boot-starter-security`.
- **Unified Integration Strategy:** Do not overwrite the team's `AuthenticationService`/`PasswordHasher`. First move `/service/{AuthenticationService,PasswordHasher}.java` into `src/main/java/edu/ukh/connect/service/`, decide as a team on a single password hashing algorithm (or support multi-prefix verification `{bcrypt}` / `{pbkdf2}` via Spring's `DelegatingPasswordEncoder`), and adapt `SpaController` + REST controllers to resolve the acting account through `AuthenticatedAccountResolver` or `SessionIdentity`.

### B. Database Migration Collisions (Beyond Simple Renumbering)
`SAAJ` `origin/main` already contains:
- `V1__campus_schema.sql`
- `V2__add_study_group_description.sql` (`alter table study_groups add column description text not null default '';`)
- `V3__retain_announcement_moderation_history.sql` (adds `moderation_records.historical_announcement_id` + `on delete set null`)

**Confirmed Collisions with `Saaj-demo`:**
1. Demo `V4__portal_fields_and_indexes.sql` also adds `study_groups.description` → **must use `ADD COLUMN IF NOT EXISTS`** (or omit that column) when porting to `SAAJ` so existing data is preserved without duplicate-column failure.
2. Demo `V3__account_recovery.sql` collides with Main `V3__retain_announcement_moderation_history.sql` → renumber Demo's unapplied migrations sequentially above Main's highest version (`V4+`).
3. Before applying `V8__club_request_concurrency_guards.sql` (`uq_active_club_name`), run a pre-check query on `SAAJ` to confirm no duplicate active club names exist:
   ```sql
   select lower(trim(name)) as normalized_name, count(*)
   from clubs
   where archived = false
   group by lower(trim(name))
   having count(*) > 1;
   ```

### C. Backend Services Comparison
- Both repositories share `AdminService`, `ClubService`, `GroupService`, and `AnnouncementService` under `edu.ukh.connect.service`.
- `SAAJ` main additionally includes `DashboardService`, `MembershipService`, and `StudentService`.
- `ClubRequestService` in `Saaj-demo` depends only on `AdminService` (`verifyAdmin`, `createClub`, `assignClubLeader`) and `JdbcTemplate` — it does not call `ClubService.joinClub` directly because `AdminService.assignClubLeader` atomically validates student existence, enrolls membership, and assigns leadership in one transaction.

### D. Routing Transition (Thymeleaf vs React SPA)
- `SAAJ` main currently serves server-rendered Thymeleaf views via `HomeController`, `ClubController`, and `AdminController` (overlapping `/`, `/clubs`, `/admin`).
- During transition, either mount the React SPA under `/app/**` or retire Thymeleaf view controllers one vertical slice at a time while keeping `/api/**` strictly JSON.

### E. Dependencies & Runtime Compatibility
- Both repositories target **Java 21**, **Spring Boot 3.4.5**, **Spring Data JPA**, **Flyway**, and **PostgreSQL** (`16` in `SAAJ` main, `18` in `Saaj-demo` — all SQL migrations are standard PostgreSQL compatible with 16+).
- `SAAJ` main includes `spring-boot-starter-thymeleaf` and `spring-security-core`; adding REST CSRF/session security requires `spring-boot-starter-security`.

### F. Production Deployment Requirements & Semester Rollover
- **Email Delivery:** The development recovery sink (`.migration-work/mail/`) is strictly for local testing and is **not** a production email delivery mechanism. Production requires an authenticated SMTP / transactional email provider and UKH university email verification / SSO policy alignment.
- **Reverse Proxy & Rate Limiting:** Production deployments behind Nginx / Cloudflare / load balancers must configure `server.forward-headers-strategy=framework` and trusted proxy ranges so IP-based login/recovery rate limiting sees real client IPs rather than the proxy IP.
- **Browser-Local Notifications:** `NotificationsBell` stores read IDs in `localStorage` keyed by `userId` (activity feed, not cross-device real-time push).
- **Safe Semester Rollover Procedure:**
  1. Keep `V5`–`V8` intact (never edit applied Flyway migrations).
  2. Insert a new `academic_terms` row (e.g., `AY26-27-S2-V01`) with `active = true` and mark the prior term `active = false`.
  3. Update `ukh.timetable.term-start-date`, `ukh.timetable.term-end-date`, and `ukh.timetable.holidays` in `application.properties` (or env vars) using verified official UKH ARO dates (e.g., Semester II starts `2027-02-07`).
  4. Replace or version-scope `lecture_sessions` for the new semester and clear/flag outdated `student_timetable_pinned_sessions` cleanly (existing `outdated` detection in `SchedulePreferenceService` handles changed sections gracefully).

---

## 8. Recommended Selective Integration Order

Integrate features in this dependency-safe order (each stage is independently shippable and testable):

1. **Stage 1 — Lecture Timetable & Free Rooms:** `V5` + `V6` + `ScheduleReads` + `SchedulePreferenceService` + `ScheduleController` + `Schedules.tsx` + `FreeRoomsPanel.tsx` + `PlanStudyGroupModal.tsx`.
2. **Stage 2 — My Day & Unified Academic Calendar:** `frontend/src/lib/academic-calendar/*` + `frontend/src/components/academic-calendar/*` + `AcademicCalendar.tsx` + `SpaController` `"/calendar"` + `Dashboard.tsx` + `CampusNav.tsx`.
3. **Stage 3 — Quick Search, Notifications Bell & PWA:** `QuickSearchModal.tsx` + `NotificationsBell.tsx` + `studyGroups.ts` (`searchStudyGroups`, `listMyStudyGroups`) + `manifest.webmanifest`, `sw.js`, icons.
4. **Stage 4 — US-11 Club Proposals:** `V7` + `V8` + `ClubRequestService` + `ClubRequestController` + `ProposeClubModal.tsx` + `Clubs.tsx` + `AdminDashboard.tsx`.
5. **Stage 5 — Frosted Glass Theme (optional visual layer):** `index.css` tokens + `Layout.tsx`.

---

## 9. Regression Testing & Verification Checklist

Before merging any stage into `UG3-SDE/SAAJ`, run:

- [ ] `npm --prefix frontend run typecheck` (0 TypeScript errors)
- [ ] `npm --prefix frontend test` (all Vitest unit & component suites, including concurrency/race/account-switch tests)
- [ ] `npm --prefix frontend run build` (clean production bundle)
- [ ] `mvn clean verify` against an isolated PostgreSQL test schema (including `ScheduleApiIntegrationTest`, `ClubRequestApiIntegrationTest` concurrent approve/reject/submit tests, and all existing backend tests)
- [ ] `BROWSER_PACKAGED=1 mvn -Dtest=BrowserIT test` (desktop 1280px & mobile 375px workflows, zero 5xx responses, zero Supabase requests)
- [ ] Verify PWA manifest (`192x192` + `512x512` icons) and confirm `/sw.js` bypasses `/api/**`, non-GET, and cross-origin requests.
