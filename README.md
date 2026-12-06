# UKH Connect

A web-based platform for university clubs and study groups at the University of Kurdistan Hewlêr (UKH).

## About the Project

UKH Connect aims to improve student collaboration by providing a centralized platform where students can discover campus clubs, receive announcements, and organize study groups.

## Verify the migration branch

Use Java 21, Maven 3.9.11, Node 24 and npm. The integration suite expects the
existing `UKH_TEST_DB_URL`, `UKH_TEST_DB_USER` and `UKH_TEST_DB_PASSWORD`
environment variables. From this repository on Fedora, run:

```bash
env -u UKH_DB_URL -u UKH_DB_USER -u UKH_DB_PASSWORD mvn -B -ntp clean verify
```

The test harness validates the direct Neon URL and requests pgJDBC
`verify-full` with the system CA bundle at `/etc/ssl/certs/ca-certificates.crt`.
It checks the connected database name (`ukh_demo_test`) and PostgreSQL major
version (18) before creating a randomly named schema. The test identity needs
permission to create and remove its own schemas. Restart tests reopen the same
schema across application contexts. Tests remove their schemas on normal
completion. GitHub Actions uses a disposable PostgreSQL 18 loopback service.

The frontend is the preserved Loxoshi React application. To verify it without
inheriting database or hosted Supabase credentials, use a clean checkout with
no frontend dotenv overrides:

```bash
mkdir -p .migration-work
(cd frontend && env -i PATH="$PATH" HOME="$PWD/../.migration-work" sh -ec 'npm ci --no-audit --no-fund && npm run typecheck && npm test && npm run build')
```

The hosted Supabase policy suites skip when their service configuration is absent.
The campus animations, public and authenticated route trees are under
`frontend/`. The frontend keeps its original notices in `frontend/docs/ATTRIBUTION.md`
and its disclosure in `frontend/AI_USAGE.md`.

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
| `accounts`, `students`, `student_courses`, `student_interests` | A student shares an account ID and owns ordered course and interest lists. `UserRepository` stores both account types. Credential columns are reserved for the authentication phase. |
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
| `src/main/resources/templates/` | Thymeleaf pages and shared fragments |
| `src/main/resources/static/` | Stylesheets and other public browser assets |
| `src/test/java/edu/ukh/connect/` | Tests organized to mirror the production packages |

## Planned platform features

- Student registration and login
- Student profiles and role-based access
- Club directory and membership management
- Club announcements
- Study group creation and joining with capacity limits
- Student, club leader, and administrator dashboards

## Later migration phases

| Phase | Implementation and acceptance |
|---|---|
| 3. Identity and profiles | Implement Spring Security sessions, cookie flags, CSRF, session rotation and expiry, login and password-recovery rate limits, single-use resets and private profile DTOs. Test role enforcement and two-account privacy. |
| 4. REST workflows | Expose the team services through transactional APIs. Use bounded pagination with stable ordering and indexed database filtering. Check page boundaries, query counts, concurrent writes and authorization. |
| 5. Frontend integration | Replace the Supabase adapters with REST calls. Compare landing and dashboard states against the visual baselines. Test keyboard access, focus, reduced motion, fallback rendering, mobile and desktop layouts and deep links. |
| 6. Production readiness | Document deployment, environment configuration, recovery and monitoring. Run dependency vulnerability scans and a security audit. Measure latency and pool use with realistic data, concurrency and warm/cold starts. Record evidence against every P2 and P3 requirement, including the two-week availability pilot and explicitly deferred stories. |

## Technologies

- **Programming Language:** Java
- **Backend Framework:** Spring Boot
- **Frontend:** React and TypeScript under `frontend/`, with the Java MVC demo served by Thymeleaf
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
