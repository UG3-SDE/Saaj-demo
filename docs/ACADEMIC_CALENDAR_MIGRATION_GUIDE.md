# UKH Connect — My Day & Academic Calendar Migration Guide

This guide documents how to migrate the **My Day** dashboard experience and **Unified Academic Calendar** (`/calendar`) from `UG3-SDE/Saaj-demo` into `UG3-SDE/SAAJ` with minimal conflicts and zero architectural rewrites.

---

## 1. Feature Architecture

Both **My Day** (embedded in `/dashboard`) and **Academic Calendar** (`/calendar`) consume a single, pure, provider-agnostic **Academic Event Engine** located under `frontend/src/lib/academic-calendar/`:

```text
Existing Lecture Timetable API (/api/schedules/*)
Existing Study Group API       (/api/study-groups)
            │
            ▼
  Academic Event Adapters (adapters.ts)
            │
            ▼
  Unified Academic Event Engine
  (types.ts · dates.ts · conflicts.ts · events.ts · export.ts · useAcademicCalendarData.ts)
            │
      ┌─────┴─────┐
      ▼           ▼
   My Day     Academic Calendar
 (/dashboard)    (/calendar)
```

### Design Principles Preserved
- **Zero new database tables or Flyway migrations** (reuses `V5__lecture_schedules.sql` and `V6__timetable_terms_and_preferences.sql` from `docs/SCHEDULES_MIGRATION_GUIDE.md`).
- **One minimal backend change:** adding `"/calendar"` to `SpaController.java` so direct navigation and browser refresh on `/calendar` resolve to `index.html`.
- **Unrestricted university-wide timetable browsing:** `/schedules` remains completely unrestricted; personal filtering applies only to `My Day` and `/calendar`.
- **Honest academic data:**
  - Study groups do not supply end times in the backend model; the engine never fabricates `endTime` or `.ics` `DTEND` for study groups (`durationCertainty: 'unknown'`).
  - Official semester dates are never invented; when `term.datesConfigured === false`, lecture occurrences are explicitly marked `provisional: true`.
- **Future provider extensibility (Phase 3 ready, not yet implemented):** `AcademicEvent.category` already reserves `'club-event' | 'deadline' | 'exam' | 'holiday'` and `sourceType: 'future-provider'` so future providers can plug in via a new adapter without rewriting `MyDay`, `CalendarGrid`, `CalendarAgenda`, or `EventDetailsModal`.

---

## 2. File Inventory

### New Files to Add During Main Repository Integration

#### Shared Academic Event Engine (`frontend/src/lib/academic-calendar/`)
- `frontend/src/lib/academic-calendar/types.ts` — `AcademicEvent`, `EventConflictInfo`, `TimelineGap`, `DailySummary`
- `frontend/src/lib/academic-calendar/dates.ts` — `Asia/Baghdad` (UTC+03:00) calendar & countdown helpers, Sat–Fri week grid, Sat-aligned month grid
- `frontend/src/lib/academic-calendar/adapters.ts` — `expandLecturesForRange`, `adaptStudyGroupsToEvents`
- `frontend/src/lib/academic-calendar/conflicts.ts` — `detectAcademicConflicts` (`confirmed` vs `possible` overlaps)
- `frontend/src/lib/academic-calendar/events.ts` — sorting, deduplication, date filtering, timeline gaps, daily summary, current/next activity finder
- `frontend/src/lib/academic-calendar/export.ts` — RFC 5545 unified `.ics` builder/downloader (reuses `foldIcsLine` from `frontend/src/lib/schedules/ics.ts`)
- `frontend/src/lib/academic-calendar/useAcademicCalendarData.ts` — shared React data hook with `AbortController`, account-switch isolation, partial-failure resilience, and ambiguous multi-section exclusion
- `frontend/src/lib/academic-calendar/index.ts` — barrel export

#### UI Components (`frontend/src/components/academic-calendar/`)
- `frontend/src/components/academic-calendar/EventDetailsModal.tsx` — accessible dialog (`Escape`, focus trap, focus restoration)
- `frontend/src/components/academic-calendar/NextActivityCard.tsx` — Next Up / Happening Now card with live countdown and edge-case states
- `frontend/src/components/academic-calendar/DailyTimeline.tsx` — chronological daily timeline + intelligent timetable gap cards
- `frontend/src/components/academic-calendar/MyDay.tsx` — My Day dashboard panel
- `frontend/src/components/academic-calendar/CalendarToolbar.tsx` — period nav, date picker, view switcher, category filters, `.ics` export, planner trigger
- `frontend/src/components/academic-calendar/CalendarGrid.tsx` — Day view, Sat–Fri Week view (with side-by-side overlap clusters), and Month view
- `frontend/src/components/academic-calendar/CalendarAgenda.tsx` — accessible chronological agenda list (default on mobile `< 768px`)

#### Page
- `frontend/src/pages/AcademicCalendar.tsx` — authenticated `/calendar` page

#### Tests
- `frontend/tests/academicCalendar.engine.test.ts`
- `frontend/tests/myDay.test.tsx`
- `frontend/tests/academicCalendar.page.test.tsx`

### Shared Files Modified (Small, Isolated Diffs)
1. `frontend/src/pages/Dashboard.tsx` — replaced `<TodaysLecturesCard />` with `<MyDay />` and updated welcome heading to `formatTimeOfDayGreeting(now)`.
2. `frontend/src/components/schedules/PlanStudyGroupModal.tsx` — added optional backward-compatible `initialMeetingAt?: string` prop.
3. `frontend/src/App.tsx` — added lazy-loaded protected route `<Route path="/calendar" ... />`.
4. `frontend/src/components/CampusNav.tsx` — added `['/calendar', 'Calendar']` to primary navigation.
5. `src/main/java/edu/ukh/connect/controller/SpaController.java` — added `"/calendar"` to `@GetMapping`.

---

## 3. Dependencies on Existing Application Functionality

### Prerequisites
- The Timetable feature described in `docs/SCHEDULES_MIGRATION_GUIDE.md` must be integrated first (`GET /api/schedules/meta`, `GET /api/schedules`, `GET/PUT /api/schedules/preferences`, and `frontend/src/lib/schedules/*`).

### Existing REST APIs Consumed (Read-Only from Calendar)
| Endpoint | Purpose | Notes |
| --- | --- | --- |
| `GET /api/schedules/meta` | Departments, days, active `term` (`startsOn`, `endsOn`, `holidays`, `datesConfigured`) | Reused via `fetchScheduleMeta` |
| `GET /api/schedules/preferences` | Saved cohort & pinned session IDs | Reused via `fetchTimetablePreferences` |
| `GET /api/schedules?mine=true&...` | Personalized student lectures | Reused via `fetchAllSchedules` |
| `GET /api/study-groups` | Study groups list (filtered client-side to `is_member \|\| is_organizer`) | Reused via `listStudyGroups` |
| `POST /api/study-groups` | Creating a study group from a timetable gap | Delegated to existing `PlanStudyGroupModal` |

### Authentication & Privacy Assumptions
- Authenticated session is supplied via `useAuth()` (`user.id`, `user.displayName`).
- `useAcademicCalendarData(userId)` immediately clears state and cancels in-flight requests when `userId` changes.
- Only the authenticated student's confirmed lectures and joined/organized study groups appear in `My Day` and `/calendar`.

### External Dependencies
- **Zero new npm or Maven dependencies** were added. Uses existing React, React Router, Lucide icons, and Tailwind CSS.

---

## 4. Compatibility Risks & Mitigation for `UG3-SDE/SAAJ`

1. **Study Group API contract differences:** If `SAAJ` returns different field names on `StudyGroup` (e.g., camelCase `meetingAt` instead of snake_case `meeting_at`), only `adaptStudyGroupsToEvents` in `frontend/src/lib/academic-calendar/adapters.ts` needs adjustment.
2. **Large study-group datasets:** Currently `useAcademicCalendarData` fetches `listStudyGroups()` and filters to `is_member || is_organizer`. If `SAAJ` later adds a dedicated `GET /api/study-groups?mine=true` or `GET /api/study-groups/me` endpoint, swap that single call in `useAcademicCalendarData.ts` without touching any UI component.
3. **Official semester dates:** `application.properties` is configured with the verified UKH Academic Calendar 2026-2027 (ARO-Version: 002, Date 30-July 2026) Semester I teaching boundaries (`2026-09-27` to `2026-12-24`) and UKH Recognised Holidays (`2026-12-25`, `2026-12-27`..`2026-12-31`, `2027-01-01`). For Semester II (`2027-02-07` onward) or future years, update `ukh.timetable.term-start-date`, `term-end-date`, and `holidays` via properties or env vars.
4. **Legacy `TodaysLecturesCard.tsx`:** Kept intact in `frontend/src/components/schedules/TodaysLecturesCard.tsx` (and its tests in `schedules.test.tsx` remain passing) so `SAAJ` can adopt `MyDay` incrementally.

---

## 5. Step-by-Step Integration Procedure into `UG3-SDE/SAAJ`

1. Verify `docs/SCHEDULES_MIGRATION_GUIDE.md` prerequisites are present in `SAAJ`.
2. Copy `frontend/src/lib/academic-calendar/` and `frontend/src/components/academic-calendar/` and `frontend/src/pages/AcademicCalendar.tsx`.
3. Apply the 5 small shared-file diffs (`Dashboard.tsx`, `PlanStudyGroupModal.tsx`, `App.tsx`, `CampusNav.tsx`, `SpaController.java`).
4. Copy the 3 Vitest suites (`academicCalendar.engine.test.ts`, `myDay.test.tsx`, `academicCalendar.page.test.tsx`).
5. Run verification checklist below.

---

## 6. Testing & Verification Checklist

- [ ] `npm --prefix frontend run typecheck` passes with 0 errors.
- [ ] `npm --prefix frontend test` passes all unit, `MyDay`, `AcademicCalendar`, `Dashboard`, and `Schedules` suites.
- [ ] `npm --prefix frontend run build` succeeds cleanly.
- [ ] `mvn clean verify` passes all backend tests (including `SpaController` forwarding for `/calendar`).
- [ ] Manual / E2E check:
  - `/dashboard` displays time-appropriate greeting, daily summary, Next Up card, timeline, and gap actions.
  - `/calendar` loads directly and survives browser refresh, supports Day/Week/Month/Agenda views, category filters, `.ics` export, and Study Group Planner launch.
  - `/schedules` still allows unrestricted university-wide browsing across all 10 departments.
  - Mobile viewport (`< 768px`) defaults `/calendar` to Agenda view with readable touch targets and no horizontal overflow.
