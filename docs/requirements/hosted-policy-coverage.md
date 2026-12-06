# Hosted policy test migration

The imported frontend commit `b736c18` contains three historical policy suites. The tables follow declaration order, including tests that used to skip without a hosted database. Spring Security, Java services, DTOs and PostgreSQL constraints now enforce the application boundary. The browser has no direct database connection or database API key. A missing HTTP operation is an architectural restriction, distinct from an executed denial assertion.

## Club suite (20)

| Original cases | Behavior | Replacement evidence |
|---|---|---|
| 1–2 | Join, leave, duplicate join | PortalApiIntegrationTest club workflow and PersistenceRestartTest membership constraints. |
| 3 | Direct membership insert | The only student self-join route takes its actor from the session. The browser cannot issue table writes. |
| 4–5, 16 | Archived join, archived visibility, active-only list | PortalApiIntegrationTest exercises an outsider and an existing member across archive and restore. |
| 6–10 | Post as leader, spoof author, cross-club mutations, ordinary student posting, member-only reads | PortalApiIntegrationTest covers publish/edit/delete, spoofing, member and outsider reads and moderator hiding. Cross-club authorization resides in the announcement service. See individual assertions for the precise combinations exercised. |
| 11–12 | Club description vs protected name, category and archive state | PortalApiIntegrationTest scoped description and non-admin checks. Administrative fields use a separate administrator controller and typed inputs. |
| 13–15, 17 | Leader self-leave, protected membership, deferred removal and roster privacy | The portal suite tests leader leave and absence of an ordinary club roster route. No ordinary club-member removal endpoint exists (deferred US-11). |
| 18–20 | Self-promotion, club administration, anonymous reads | PortalApiIntegrationTest role-escalation, administrator and anonymous route checks. |

## Profile suite (14)

| Original cases | Behavior | Replacement evidence |
|---|---|---|
| 1–2 | Registration creates profile, owner edits permitted fields | IdentityIntegrationTest registers, reads and updates through the authenticated session. |
| 3, 5–6 | Edit peer, mutate protected columns, direct row creation/deletion | The update target is always the session owner. Unknown fields fail deserialization. Student APIs expose no direct profile insert/delete. IdentityIntegrationTest exercises protected input rejection. |
| 4, 8 | Public profile fields, private email and roles | PublicProfile projection, StudentProfileTest and IdentityIntegrationTest check public and private representations. Database storage differs from the historical schema. |
| 7, 11–12 | Validated atomic replacement of profile, courses and interests, rollback | StudentProfileTest checks failed updates retain old values. IdentityIntegrationTest checks the owner projection after invalid input. PersistenceRestartTest checks durable course and interest rows. |
| 9–10, 13–14 | Anonymous and peer access to departments, tags and profile mutation | Protected API namespace and session-derived owner. No HTTP table, department-write, or standalone tag mutation endpoints. Anonymous route checks live in the portal and identity suites. |

## Study group suite (9)

| Original cases | Behavior | Replacement evidence |
|---|---|---|
| 1–3 | Organizer enrolled, future meeting validation, eligible participation | PortalApiIntegrationTest group lifecycle, GroupServiceTest and PersistenceRestartTest. |
| 4–5 | Duplicate membership, final seat under contention | PersistenceRestartTest checks uniqueness. GroupServiceTest exercises transactions and capacity races. PortalApiIntegrationTest sends five competing HTTP requests for one remaining seat. |
| 6–9 | Organizer leave, participant list privacy, unauthorized edits, cancelled group joins | PortalApiIntegrationTest covers organizer-leave denial, member and outsider projections, non-organizer actions and post-moderation participation. |

Run the Java verification and live-browser commands in the root README. This is a mapping of the 43 historical cases to current enforcement and evidence. It is not a count of 43 independently executed replacement tests.
