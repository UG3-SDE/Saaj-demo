# UKH Connect

A web-based platform for university clubs and study groups at the University of Kurdistan Hewlêr (UKH).

## About the Project

UKH Connect aims to improve student collaboration by providing a centralized platform where students can discover campus clubs, receive announcements, and organize study groups.

## Run on Fedora

Use Java 21, Maven 3.9.11, Node 24, npm and Python 3. From the demo checkout, install and compile the React application before packaging or verifying Java. The Maven resources step copies the built site into the Spring Boot JAR. The Java route regression checks for the compiled entry point.

```bash
git clone --branch feature/fullstack-migration https://github.com/UG3-SDE/Saaj-demo.git
cd Saaj-demo
(cd frontend && npm ci --no-audit --no-fund && npm run typecheck && npm test && npm run build)
```

For independent review, create an empty `ukh_demo` database in your own Neon PostgreSQL 18 project. Use a database role from that project with permission to create tables in the database. Set these variables privately using the direct Neon endpoint and credentials from your project:

| Variable | Value |
|---|---|
| `UKH_DB_URL` | `jdbc:postgresql://<your-direct-neon-host>/ukh_demo?sslmode=verify-full` |
| `UKH_DB_USER` | Your database role |
| `UKH_DB_PASSWORD` | Your database role's password |

Keep credential files outside the checkout. In a fresh shell, load your private file without printing it:

```bash
read -r -p 'Path to your private database environment file: ' ukh_env_file
set -a
source "$ukh_env_file"
set +a
unset ukh_env_file
```

The development runner accepts a direct Neon JDBC URL for **ukh_demo** and separate `UKH_DB_USER` and `UKH_DB_PASSWORD` values. It enforces verified TLS with the Fedora CA bundle. On an already initialized database, run:

```bash
python3 scripts/dev.py
```

Initialize your own empty **ukh_demo** using `python3 scripts/dev.py --initialize-approved-demo`. This starts the backend with Flyway and synthetic fixtures enabled. Stop it with Ctrl+C and restart normally. Obtain the database owner's explicit approval before running migrations on a shared database.

In a second terminal, start React with hot reload. Vite forwards `/api` requests to Spring on loopback port 8080.

```bash
cd /path/to/Saaj-demo/frontend
env -i PATH="$PATH" HOME="$HOME" npm run dev
```

Open `http://localhost:5173` for hot reload or `http://localhost:8080` for the compiled same-origin application. Recovery messages in the dev profile link to port 5173.

## Verify locally

Run these from the repository root after the frontend build. Browser verification requires a Chromium-family browser and compatible ChromeDriver. The harness detects the local Helium installation or accepts executable paths through `CHROME_BINARY` and `CHROMEDRIVER`.

Create a separate empty `ukh_demo_test` database in your own Neon project and export `UKH_TEST_DB_URL`, `UKH_TEST_DB_USER` and `UKH_TEST_DB_PASSWORD` for it. Use a direct JDBC URL with the test database name. The test role needs permission to create and remove its own temporary schemas.

```bash
env -u UKH_DB_URL -u UKH_DB_USER -u UKH_DB_PASSWORD mvn -B -ntp clean verify
env -u UKH_DB_URL -u UKH_DB_USER -u UKH_DB_PASSWORD BROWSER_PACKAGED=1 mvn -B -ntp -Dtest=BrowserIT test
env -u UKH_DB_URL -u UKH_DB_USER -u UKH_DB_PASSWORD -u BROWSER_PACKAGED mvn -B -ntp -Dtest=BrowserIT test
```

The integration suite uses `UKH_TEST_DB_URL`, `UKH_TEST_DB_USER` and `UKH_TEST_DB_PASSWORD`, verifies TLS and checks `ukh_demo_test` and PostgreSQL 18 before creating its own random schema. Restart tests reopen the same schema. Browser recovery uses a temporary local mail sink. CI runs the Java and frontend suites against a disposable PostgreSQL 18 service. The live browser check is a separate local command.

### Identity and recovery

Spring stores the authenticated identity in a server-side HTTP session. The
browser receives an HTTP-only, same-site cookie. Production configuration
requires HTTPS for that cookie. The loopback-only `dev` profile allows HTTP
during local development. State-changing API calls obtain a CSRF token from
`GET /api/auth/csrf` and send it in the returned header. Login rotates the
session ID and CSRF token. Password reset invalidates existing sessions.

The development recovery sink writes private mail files to
`.migration-work/mail/`. Open the reset link from the newest message for your
synthetic account. Treat the local mail file as sensitive and delete it after
use. Reset links expire after 20 minutes and can be used once. The development
sink sends no external messages.

Profile validation and the peer projection adapt SAAJ PR #59 (`bb3d6da`,
sinaahmad045). The US-02 model regression tests come from SAAJ PR #63
(`43e90b5`, sinaahmad045). Credentials remain in the account storage layer.

### Schema and migrations

Flyway manages the schema and Hibernate validates the mappings. Test migrations
include synthetic campus fixtures. The demo groups are scheduled relative to
the seed date in Asia/Baghdad. The default application configuration disables
automatic migration. Applying migrations to `ukh_demo` requires separate
approval. Keep applied versioned scripts intact and add schema changes under
`src/main/resources/db/migration/`.

| Tables | Relationship and code owner |
|---|---|
| `accounts`, `students`, `student_courses`, `student_interests` | A student shares an account ID and owns ordered course and interest lists. `UserRepository` stores both account types. Account credentials support session authentication. |
| `clubs`, `club_memberships`, `club_leaders` | A student can join each club once. Leadership references an existing membership. `ClubRepository` manages this aggregate for both club services. |
| `announcements` | Each announcement belongs to one club. `AnnouncementRepository` provides persistence and a member-scoped visible list. |
| `study_groups`, `group_participants` | Each group has an organizer and an optional club. `GroupService` uses `GroupRepository` to lock a group before counting or changing seats through `ParticipantRepository`. The organizer occupies the first seat. |
| `administrators`, `moderation_records` | Administrator assignments reference accounts. Each audit row identifies the acting account and one announcement or group. `ModerationRepository` stores the action in the same transaction as the moderation decision. |

## Where to place code

Application code starts in `src/main/java/edu/ukh/connect/`. Keep `UkhConnectApplication` at that root so Spring discovers components in its subpackages.

| Location | Responsibility |
|---|---|
| `model/` | Domain classes and their validation, including User, Student, Club and Group |
| `repository/` | Storage and lookup operations |
| `service/` | Business operations and authorization checks |
| `controller/` | HTTP routes and the model passed to views |
| `config/` | Spring transaction configuration |
| `frontend/src/` | React pages, campus animation and same-origin REST client |
| `src/main/resources/static/` | Stylesheets and other public browser assets |
| `src/test/java/edu/ukh/connect/` | Tests organized to mirror the production packages |

## Platform features

- Student registration and login
- Student profiles and role-based access
- Club directory and membership management
- Club announcements
- Study group creation and joining with capacity limits
- Student, club leader, and administrator dashboards

## Migration acceptance criteria

| Phase | Implementation and acceptance |
|---|---|
| 3. Identity and profiles | Implement Spring Security sessions, cookie flags, CSRF, session rotation and expiry, login and password-recovery rate limits, single-use resets and private profile DTOs. Test role enforcement and two-account privacy. |
| 4. REST workflows | Expose the team services through transactional APIs. Use bounded pagination with stable ordering and indexed database filtering. Check page boundaries, query counts, concurrent writes and authorization. |
| 5. Frontend integration | Replace the Supabase adapters with REST calls. Compare landing and dashboard states against the visual baselines. Test keyboard access, focus, reduced motion, fallback rendering, mobile and desktop layouts and deep links. |
| 6. Production readiness | Document deployment, environment configuration, recovery and monitoring. Run dependency vulnerability scans and a security audit. Measure latency and pool use with realistic data, concurrency and warm/cold starts. Record evidence against every P2 and P3 requirement, including the two-week availability pilot and explicitly deferred stories. |

## Technologies

- **Programming Language:** Java
- **Backend Framework:** Spring Boot
- **Frontend:** React and TypeScript under `frontend/`, served from the Spring Boot JAR
- **Architecture:** Layered MVC
- **Version Control:** Git & GitHub
- **Development Methodology:** Scrum

## Team Members

| Name | Role |
|---|---|
| Sina Ahmed | ScrumMaster |
| Ahmed Jawdat | Product Owner |
| Jenyar Saman | Technical Lead |
| Aland Seerwan | Developer |
| Arman Ashti | Developer |

Developed by **Team SAAJ** for the CSE301 Software Engineering and Development course.

All team members contribute to the development of UKH Connect.
