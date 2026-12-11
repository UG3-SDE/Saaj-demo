# UKH Connect — Lecture Schedules Migration Guide (`Saaj-demo` → `SAAJ` Main)

This guide documents everything another developer needs to integrate the **UKH Lecture Timetable & Smart Study Group Planner** feature from `UG3-SDE/Saaj-demo` into the official team repository `UG3-SDE/SAAJ` cleanly, safely, and without rewriting unrelated subsystems.

---

## A. Feature Inventory

### Backend (Java 21 / Spring Boot 3.4.5 / PostgreSQL)
| Component | Path | Responsibility |
|---|---|---|
| `ScheduleReads` | `src/main/java/edu/ukh/connect/api/ScheduleReads.java` | Bounded, indexed SQL read projections (`meta()`, `sessions(...)`) with cohort-aware `mine=true` matching and active `academic_terms` loading. Takes plain `Long actorId` (decoupled from Spring Security principal type). |
| `SchedulePreferenceService` | `src/main/java/edu/ukh/connect/api/SchedulePreferenceService.java` | Transactional CRUD + metadata validation for account-scoped personal cohort (`student_timetable_preferences`) and explicitly pinned sessions (`student_timetable_pinned_sessions`). Takes plain `Long actorId`. |
| `ScheduleController` | `src/main/java/edu/ukh/connect/api/ScheduleController.java` | Thin REST controller exposing `/api/schedules/meta`, `/api/schedules`, `/api/schedules/rooms/free`, and `/api/schedules/preferences`. Only class that resolves `actorId` from `@AuthenticationPrincipal`. |
| `V5__lecture_schedules.sql` | `src/main/resources/db/migration/V5__lecture_schedules.sql` | Creates `lecture_sessions` table, check constraints, 3 indexes, and imports 868 normalized AY26–27 Semester I (V-08) sessions. |
| `V6__timetable_terms_and_preferences.sql` | `src/main/resources/db/migration/V6__timetable_terms_and_preferences.sql` | Creates `academic_terms`, `student_timetable_preferences`, and `student_timetable_pinned_sessions` referencing only `V1` `accounts(user_id)` and `V5` `lecture_sessions(id)`. |
| `ScheduleApiIntegrationTest` | `src/test/java/edu/ukh/connect/api/ScheduleApiIntegrationTest.java` | Full-stack HTTP + PostgreSQL integration tests for V5/V6 migrations, pagination (>200), unrestricted cross-department browsing, account isolation, and cohort-scoped `My Courses`. |

### Frontend (React 19 / TypeScript / Vite 8 / Tailwind CSS 4)
| Component | Path | Responsibility |
|---|---|---|
| Schedule Types | `frontend/src/lib/schedules/types.ts` | Pure TypeScript interfaces and `ACADEMIC_DAYS` / `DAY_LABELS` constants. |
| Schedule API Client | `frontend/src/lib/schedules/api.ts` | REST wrappers (`fetchScheduleMeta`, `fetchSchedules`, multi-page `fetchAllSchedules`, preference CRUD). |
| Account Preferences | `frontend/src/lib/schedules/preferences.ts` | Account-scoped `localStorage` cache (`ukh.timetable.cohort.v2.<userId>`) + `validateCohortAgainstMeta`. |
| Conflict Detection | `frontend/src/lib/schedules/conflicts.ts` | Pure overlap detection (ignores shared identical lectures, adjacent slots, by-appointment) + multi-section ambiguity detector. |
| Free-Slot Engine | `frontend/src/lib/schedules/freeSlots.ts` | Adaptive campus-hour gap finder (morning + evening PG cohorts), existing study-group commitment filtering, semester boundary/holiday awareness. |
| Calendar Export | `frontend/src/lib/schedules/ics.ts` | RFC 5545 `.ics` generator with 75-octet folding, `Asia/Baghdad` VTIMEZONE, `UNTIL=` semester boundaries + `EXDATE` holidays when dates are configured, provisional single-week non-recurring export when dates are unconfigured, and expired-semester guard. |
| Free Room Finder | `frontend/src/lib/schedules/rooms.ts` & `frontend/src/components/schedules/FreeRoomsPanel.tsx` | Empty Classroom Finder (`GET /api/schedules/rooms/free`) showing available campus rooms, free duration, occupied rooms opening soon, and one-click study-group location prefill. |
| Barrel Export | `frontend/src/lib/schedules/index.ts` | Re-exports all schedule utilities cleanly. |
| Study Group Planner | `frontend/src/components/schedules/PlanStudyGroupModal.tsx` | Accessible dialog (initial focus, focus trap, focus restoration, Escape) that detects existing course study groups, suggests timetable-based free slots, and reuses `createStudyGroup`. |
| Dashboard Widget | `frontend/src/components/schedules/TodaysLecturesCard.tsx` | Lightweight Dashboard card using personalized `mine=true` logic (with saved-cohort fallback when no courses/pins exist), semester-boundary & verified-holiday awareness, `In progress` / `Next up` / `Completed` states, next-teaching-day preview, account-switch isolation, and Retry error handling. |
| Timetable Page | `frontend/src/pages/Schedules.tsx` | Main `/schedules` page: department quick-picker, unrestricted browsing, `My Courses` with section pinning, Load More pagination, shareable URLs, and `.ics` export. |
| Unit & Component Tests | `frontend/tests/schedules.test.tsx` | Vitest + React Testing Library suite covering all helpers, pagination, modal state/a11y, and dashboard error handling. |

---

## B. File Migration Manifest

| Action in `SAAJ` Main | File(s) | Notes & Dependencies |
|---|---|---|
| **Add as-is** | `frontend/src/lib/schedules/*`, `frontend/src/components/schedules/*`, `frontend/src/pages/Schedules.tsx`, `frontend/tests/schedules.test.tsx` | Standalone modular frontend feature. Depends only on `frontend/src/lib/api.ts`, `auth.tsx`, `time.ts`, `schemas.ts`, `studyGroups.ts`, `components/ui.tsx`, `lucide-react`, `react-router-dom`. |
| **Add as-is** | `ScheduleReads.java`, `SchedulePreferenceService.java` | Depends only on Spring `JdbcTemplate`, `PortalReads.Page` (or equivalent `Page<T>` record), and V5/V6 tables. Zero coupling to `Student.java` or `SessionIdentity`. |
| **Add & Adapt** | `ScheduleController.java`, `ScheduleApiIntegrationTest.java` | Adapt `@AuthenticationPrincipal SessionIdentity` to whatever authentication principal mechanism `SAAJ` main adopts (e.g., `java.security.Principal` or Spring Security principal resolving `Long actorId`). |
| **Add with Free Version Number** | `V5__lecture_schedules.sql` → `V<N>__lecture_schedules.sql`<br>`V6__timetable_terms_and_preferences.sql` → `V<N+1>__timetable_terms_and_preferences.sql` | **CRITICAL:** Check `SAAJ` main's `src/main/resources/db/migration/` first and assign the next unused Flyway version numbers (e.g., `V3`/`V4` or higher). |
| **Modify (Small Integration Points)** | `App.tsx`, `CampusNav.tsx`, `Dashboard.tsx`, `CreateStudyGroup.tsx`, `SpaController.java`, `application.properties` | Add `/schedules` route, nav link, `<TodaysLecturesCard />` (1 line), optional `?title=&topic=` query-param prefill, SPA forward path, and optional `ukh.timetable.*` properties. |
| **Exclude from Migration** | `PROGRESS.md`, `MIGRATION_PROGRESS.md`, `scripts/dev.py`, `.migration-work/` | Demo-specific tracking and local runner artifacts; do not merge into `SAAJ` main. |

---

## C. Dependency Inventory

| Dependency | Version in `Saaj-demo` | Present in `SAAJ` Main? | Notes |
|---|---|---|---|
| Java / Spring Boot | Java 21 / Boot `3.4.5` | **Yes** | Identical. |
| `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `postgresql`, `flyway-core`, `flyway-database-postgresql` | Boot managed + Flyway `11.19.1` | **Yes** (default Flyway) | If `SAAJ` main runs PostgreSQL 18, set `<flyway.version>11.19.1</flyway.version>` in `pom.xml`. |
| `spring-boot-starter-security` | Boot `3.4.5` | **Not yet** | Required for session/CSRF protection of `/api/schedules/**` once REST API + React auth are integrated into main. |
| React, TypeScript, Vite, Tailwind, `react-router-dom`, `lucide-react`, `zod`, Vitest | See `frontend/package.json` | **Not yet** (main uses Thymeleaf) | Migrated together when the React frontend is adopted in `SAAJ` main. |
| Existing DB Tables | `accounts(user_id)`, `student_courses(user_id, value)` | **Yes** (in `V1__campus_schema.sql`) | Zero dependency on demo-only `V2`–`V4` tables or columns! |
| Existing Services | `POST /api/study-groups`, `GET /api/study-groups` | **Service exists** (`GroupService`) | Planner reuses the existing study-group creation & listing workflow without duplicating business rules. |

---

## D. Database Migration Instructions

1. **Required tables:** `lecture_sessions`, `academic_terms`, `student_timetable_preferences`, `student_timetable_pinned_sessions`.
2. **Prerequisites:** Only `V1__campus_schema.sql` (`accounts(user_id)` and `student_courses(user_id, value)`). Does **not** require `Saaj-demo`'s `V2`, `V3`, or `V4` migrations.
3. **Flyway version collision handling:**
   - As of this audit, `SAAJ` main has `V1__campus_schema.sql` and `V2__add_study_group_description.sql`.
   - Never overwrite or renumber applied migrations in `SAAJ` main.
   - Rename `V5__lecture_schedules.sql` and `V6__timetable_terms_and_preferences.sql` to the next unused sequential versions (e.g., `V<next>__lecture_schedules.sql` and `V<next+1>__timetable_terms_and_preferences.sql`) at integration time.
4. **Configuration properties (`application.properties`):**
   ```properties
   ukh.timetable.term-start-date=
   ukh.timetable.term-end-date=
   ukh.timetable.holidays=
   ```
   - Leave blank until official UKH semester start/end dates and holidays are verified (provisional single-week `.ics` exports are used when blank).
   - When configured, values must be ISO-8601 (`YYYY-MM-DD`) and `term-start-date <= term-end-date`; malformed dates or inverted ranges are rejected at startup by `ScheduleReads`.
5. **Rollback / recovery:** All 4 tables are strictly additive and isolated. If a non-production rollback is ever required, dropping the 4 timetable tables has zero impact on `accounts`, `students`, `clubs`, `announcements`, or `study_groups`.

---

## E. Integration Points (Shared Application Files)

| File | Exact Change Required |
|---|---|
| `frontend/src/App.tsx` | Lazy-load `Schedules` and add `<Route path="/schedules" element={<ProtectedRoute><Schedules /></ProtectedRoute>} />`. |
| `frontend/src/components/CampusNav.tsx` | Add `['/schedules', 'Timetable']` to `primary` navigation links. |
| `frontend/src/pages/Dashboard.tsx` | Add `Lecture timetable` pill link and `<TodaysLecturesCard userId={user?.id || ''} nowMs={now} />`. |
| `frontend/src/pages/CreateStudyGroup.tsx` | Optional: read `useSearchParams()` `title` and `topic` as `defaultValue`. |
| `SpaController.java` | Include `"/schedules"` in the SPA forward `@GetMapping`. |
| `application.properties` | Add the 3 optional `ukh.timetable.*` properties. |

---

## F. Compatibility Risks & Recommended Resolutions

| Risk | Cause | Recommended Resolution |
|---|---|---|
| **Flyway version collision** | `Saaj-demo` `V2`–`V4` differ from `SAAJ` main's `V2__add_study_group_description.sql`. | Assign fresh sequential `V<N>` / `V<N+1>` numbers when copying the two timetable migrations into `SAAJ` main. |
| **Authentication principal mismatch** | `Saaj-demo` uses `@AuthenticationPrincipal SessionIdentity`; `SAAJ` main currently uses `java.security.Principal` without Spring Security. | Only `ScheduleController` touches `SessionIdentity`. Adapt its `principal.id()` lookup to `SAAJ` main's finalized auth mechanism; `ScheduleReads` and `SchedulePreferenceService` need zero changes. |
| **Page DTO mismatch** | `ScheduleController` returns `PortalReads.Page<LectureSessionView>`. | If `SAAJ` main uses a different pagination wrapper, define a 1-line `record SchedulePage<T>(List<T> items, boolean hasMore)` in the schedule package. |
| **Thymeleaf vs. React cutover** | `SAAJ` main still serves Thymeleaf templates. | Integrate the backend timetable endpoints first (or alongside the React SPA migration). The REST API works identically under either setup. |
| **PostgreSQL / Flyway version** | PostgreSQL 18 requires Flyway 11.x. | Pin `<flyway.version>11.19.1</flyway.version>` in `SAAJ` main's `pom.xml` if targeting PostgreSQL 18. |

---

## G. Step-by-Step Future Migration Procedure

> Do **not** blindly merge `Saaj-demo` into `SAAJ` main. Use selective file migration on a focused integration branch:

1. Sync your local `SAAJ` checkout with `origin/main` and inspect recent team commits.
2. Create a dedicated integration branch in `SAAJ` (e.g., `git checkout -b feature/lecture-schedules`).
3. Inspect `SAAJ`'s `src/main/resources/db/migration/` to find the highest existing `V<k>` version.
4. Copy `V5__lecture_schedules.sql` → `V<k+1>__lecture_schedules.sql` and `V6__timetable_terms_and_preferences.sql` → `V<k+2>__timetable_terms_and_preferences.sql`.
5. Copy `ScheduleReads.java`, `SchedulePreferenceService.java`, `ScheduleController.java`, and `ScheduleApiIntegrationTest.java`; adapt the principal lookup in `ScheduleController` if `SAAJ` main's auth differs.
6. Add the 3 optional `ukh.timetable.*` properties to `application.properties` and `/schedules` to SPA forwarding.
7. Copy `frontend/src/lib/schedules/`, `frontend/src/components/schedules/`, `frontend/src/pages/Schedules.tsx`, and `frontend/tests/schedules.test.tsx`.
8. Apply the 4 small UI wiring edits (`App.tsx`, `CampusNav.tsx`, `Dashboard.tsx`, `CreateStudyGroup.tsx`).
9. Run `npm --prefix frontend run typecheck && npm --prefix frontend test && npm --prefix frontend run build`.
10. Run `mvn -B -ntp clean verify` against an isolated test schema on PostgreSQL.
11. Perform a live browser smoke test (desktop + mobile 375px) across `/schedules`, `/dashboard`, and the Plan Study Group modal.
12. Open a focused pull request in `UG3-SDE/SAAJ` with test results and obtain team review before merging.

---

## H. Migration Verification Checklist

- [ ] `mvn -B -ntp clean verify` passes all existing `SAAJ` main tests + `ScheduleApiIntegrationTest`.
- [ ] Existing `accounts`, `students`, `clubs`, `announcements`, `study_groups`, and `moderation_records` data and workflows remain untouched and passing.
- [ ] All 10 UKH departments and 868 sessions load via `GET /api/schedules/meta` and paginated `GET /api/schedules`.
- [ ] Authenticated students can browse any department/level/section without restriction.
- [ ] `My Courses` scopes multi-section modules (e.g., `AES103`, `CSE301`) to the student's saved cohort while preserving cross-department electives and pinned sessions.
- [ ] Preferences are isolated per account (no cross-account leakage on shared browsers).
- [ ] `.ics` export downloads complete multi-page results and respects configured semester boundaries.
- [ ] Study Group Planner reuses `POST /api/study-groups`, clears stale state on cohort change, and passes keyboard accessibility checks.
- [ ] Dashboard `Today's lectures` displays accurate personal lectures and shows an error + Retry button on API failure.

---

## I. Remaining Decisions (To Confirm Before Main Integration)

1. **Official UKH Academic Term Dates:** Confirm official semester start date, end date, and holiday dates with UKH Registry to populate `ukh.timetable.term-start-date`, `ukh.timetable.term-end-date`, and `ukh.timetable.holidays`.
2. **Main Repository Auth Mechanism:** Confirm whether `SAAJ` main adopts `Saaj-demo`'s `IdentitySecurity` or another Spring Security configuration before adapting `ScheduleController`.
3. **Future Admin Timetable Import (Priority 4 — Deferred):** Decide in a future milestone whether to add an admin CSV/Excel upload + preview + version-publish workflow so new semester timetables can be published without Flyway migrations.
