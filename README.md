<div align="center">

# UKHConnect

**The modern digital campus platform for the University of Kurdistan Hewlêr (UKH).**

*Unified daily schedules, academic calendar, university-wide lecture timetables, free classroom finder, student clubs, and course study groups — crafted with a frosted-glass campus experience.*

[![Java 21](https://img.shields.io/badge/Java-21-0b1a36?style=flat-square&logo=openjdk&logoColor=white)](https://adoptium.net/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.5-1b376b?style=flat-square&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![React & TypeScript](https://img.shields.io/badge/React%20%2B%20TypeScript-Vite-2563eb?style=flat-square&logo=react&logoColor=white)](https://react.dev/)
[![PostgreSQL 18](https://img.shields.io/badge/PostgreSQL-18-0b1a36?style=flat-square&logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![PWA Ready](https://img.shields.io/badge/PWA-Installable-1d4ed8?style=flat-square)](frontend/public/manifest.webmanifest)

</div>

---

## ✨ What UKHConnect Does

UKHConnect brings everyday student life at UKH into one cohesive, fast, and privacy-conscious web application.

### 🗓️ My Day — Your Personalized Academic Workspace
- **Time-aware greeting & daily summary** in `Asia/Baghdad` showing lectures today, joined study groups, remaining commitments, and estimated timetable gaps.
- **Next Up / Happening Now card** with live automatic countdowns and quick access to lecture rooms or study group details.
- **Unified daily timeline** merging confirmed personal lectures and joined/organized study groups chronologically — with **smart timetable gap cards** that launch the Study Group Planner prefilled for open windows (and automatically disable expired gaps).
- **Next academic day preview** respecting the UKH Saturday–Thursday teaching week, verified holidays, and Friday study groups.

### 📅 Unified Academic Calendar (`/calendar`)
- **Four responsive views:** `Day`, `Week` (Saturday–Friday), `Month`, and accessible `Agenda` (default on mobile).
- **Filter-independent conflict detection** distinguishing confirmed interval overlaps from possible overlaps on unknown-duration study groups.
- **Official UKH AY26–27 Semester I boundaries** (`2026-09-27` to `2026-12-24`) and UKH Recognised Holidays built in.
- **RFC 5545 `.ics` calendar export** scoped to your selected range and categories.

### 🏫 University-Wide Lecture Timetable & Free Rooms (`/schedules`)
- **Unrestricted campus browsing** across all **10 UKH departments** and **868 lecture sessions** (AY26–27 Semester I, V08) with Weekly Grid and List views, cascading Department → Level → Major filters, and instant search.
- **My Courses & section pinning:** match enrolled courses accurately without duplicate section clutter; pin specific sections independently of active filters.
- **Empty Classroom Finder (Free Rooms):** spot classrooms with no scheduled lecture at any UKH day/time, filter by floor/wing and minimum free window (`30m`–`2h+`), and launch a study group in that room with one click.

### 🤝 Study Groups, Clubs & Campus Governance
- **Smart Study Group Planner:** pick any UKH course and cohort to surface existing open groups or schedule in a free gap between lectures, backed by transactional seat-locking to prevent overbooking.
- **Student Clubs & Announcements:** discover active clubs, join/leave, and read club leader announcements in one place.
- **Club Creation Proposals (US-11):** students can propose new clubs directly from `/clubs`; administrators review, approve (auto-creating the club and assigning the founding leader under row-level locks), or reject with a recorded reason.
- **Role-based dashboards:** dedicated Student, Club Leader, and Administrator workflows with persistent moderation audit trails.

### ⚡ Speed, Polish & Security
- **Global Quick Search (`Ctrl+K`):** jump across lectures, rooms, clubs, and study groups from anywhere in the portal using bounded server-side search.
- **Activity Notification Center:** unread club announcements and upcoming study group sessions with account-isolated read tracking.
- **Frosted Glass Campus Design & PWA:** translucent glass UI over UKH campus photography, reduced-motion support, and installable PWA manifest with a strictly network-only service worker (never caching `/api/**` or private student data).
- **Hardened Authentication:** Spring Security server-side HTTP-only sessions, CSRF protection, session rotation on login, login/recovery rate limiting, single-use password reset links, and strict student profile privacy.

---

## 🏗️ Architecture & Tech Stack

| Layer | Technology |
| --- | --- |
| **Frontend** | React, TypeScript, Vite, Tailwind CSS, Framer Motion, Lucide Icons |
| **Backend** | Java 21, Spring Boot 3.4.5, Spring Security, Spring Data JPA, JDBC |
| **Database** | PostgreSQL 18 (Neon), Flyway versioned migrations (`V1`–`V8`), verified TLS |
| **Testing** | Vitest + React Testing Library (100 tests), JUnit 5 + Spring Boot + PostgreSQL concurrency tests (49 tests), Live Chrome E2E (`BrowserIT`) |

```text
React + TypeScript (Vite / PWA)
        │  Same-origin REST (/api/**) + HTTP-only Session + CSRF
        ▼
Spring Boot 3.4.5 (Controllers → Services → JPA / JDBC)
        │  Verified TLS + Bounded HikariCP Pool
        ▼
PostgreSQL 18 (Flyway V1–V8)
```

---

## 🚀 Quick Start (Local Development)

### Prerequisites
- **Java 21** (Temurin) & **Maven 3.9+**
- **Node.js 24+** & **npm**
- **PostgreSQL 18** database (e.g., Neon) with private credentials stored outside the repo:

| Environment Variable | Description |
| --- | --- |
| `UKH_DB_URL` | `jdbc:postgresql://<host>/ukh_demo?sslmode=verify-full` |
| `UKH_DB_USER` | Database role username |
| `UKH_DB_PASSWORD` | Database role password |

### 1. Build the frontend
```bash
cd frontend
npm ci --no-audit --no-fund
npm run build
```

### 2. Start the Spring Boot backend (Terminal 1 — port `8080`)
```bash
source ~/.config/saaj-demo/db.env
mvn spring-boot:run
```
> *Tip:* You can also run `python3 scripts/dev.py` (or `--initialize-approved-demo` on a brand-new empty demo database after obtaining owner approval).

### 3. Start the Vite dev server with hot reload (Terminal 2 — port `5173`)
```bash
cd frontend
npm run dev
```

Open **`http://localhost:5173`** (or **`http://localhost:8080`** for the compiled same-origin app).

---

## 🧪 Running Tests & Verification

```bash
# Frontend: TypeScript check, 100 Vitest tests, and production build
npm --prefix frontend run typecheck
npm --prefix frontend test
npm --prefix frontend run build

# Backend: 49 JUnit & PostgreSQL integration/concurrency tests (isolated test schema)
env -u UKH_DB_URL -u UKH_DB_USER -u UKH_DB_PASSWORD mvn -B -ntp clean verify

# Packaged Live Browser E2E (desktop + 375px mobile, requires Chromium + ChromeDriver)
env -u UKH_DB_URL -u UKH_DB_USER -u UKH_DB_PASSWORD BROWSER_PACKAGED=1 mvn -B -ntp -Dtest=BrowserIT test
```

> Integration tests connect exclusively to `UKH_TEST_DB_URL` (`ukh_demo_test`), validate PostgreSQL 18 + TLS, run Flyway migrations in an isolated temporary schema, and clean up automatically.

---

## 📚 Documentation & Migration Guides

- **[Master Integration Guide for `UG3-SDE/SAAJ`](docs/SAAJ_MAIN_MIGRATION_GUIDE.md)** — complete feature inventory, API contracts, `V5`–`V8` Flyway migration strategy, and 5-stage selective integration order.
- **[Timetable & Study Group Planner Guide](docs/SCHEDULES_MIGRATION_GUIDE.md)** — timetable schema, cohort matching, pagination, and `.ics` export architecture.
- **[My Day & Academic Calendar Guide](docs/ACADEMIC_CALENDAR_MIGRATION_GUIDE.md)** — shared Academic Event Engine, adapters, conflict detection, and frontend modularity.

---

## 👥 Team SAAJ

Developed by **Team SAAJ** for the **CSE301 Software Engineering and Development** course at the University of Kurdistan Hewlêr (UKH).

| Name | Role |
| --- | --- |
| **Sina Ahmed** | ScrumMaster |
| **Ahmed Jawdat** | Product Owner |
| **Jenyar Saman** | Technical Lead |
| **Aland Seerwan** | Developer |
| **Arman Ashti** | Developer |

*Attribution: Profile validation, peer projection, and US-02 model regression tests adapt Team SAAJ PR #59 (`bb3d6da`) and PR #63 (`43e90b5`); PostgreSQL persistence builds on Team SAAJ PR #62.*
