# Permissions Matrix

| Entity | Read (`SELECT`) | Insert | Update | Delete / Archive / Cancel |
|---|---|---|---|---|
| **profiles** | Signed-in users only (`anon` denied); contains no email or role column | Auth signup trigger only | Own profile only (`id = auth.uid()`) via RLS & `update_my_profile` RPC | Cascade on auth user deletion only |
| **profile_courses** | Signed-in users only (`anon` denied) | Own rows only (`profile_id = auth.uid()`, max 20) via `update_my_profile` / RLS | Own rows only (`profile_id = auth.uid()`) | Own rows only (`profile_id = auth.uid()`) |
| **profile_interests** | Signed-in users only (`anon` denied) | Own rows only (`profile_id = auth.uid()`, max 20) via `update_my_profile` / RLS | Own rows only (`profile_id = auth.uid()`) | Own rows only (`profile_id = auth.uid()`) |
| **departments** | Signed-in users only | SQL Editor / Admin only | SQL Editor / Admin only | SQL Editor / Admin only |
| **admins** | Admins only (`is_admin()`) | SQL Editor bootstrap only | None | SQL Editor only |
| **clubs** | Active clubs: signed-in users (`list_active_clubs` on `/clubs`). Archived clubs: existing members & admins only (`list_clubs`) | Admin RPC `admin_create_club` | Admin (all fields); Assigned Club Leader (`short_description`, `description` via `update_club_description`) | Admin RPC `admin_set_club_archived`. No hard delete. |
| **club_memberships** | Own row (`user_id = auth.uid()`) and Admins (`is_admin()`). Aggregate counts via `list_active_clubs` / `list_clubs`. *(Leader roster access removed per deferred `US-11`)* | RPC `join_club` (active clubs only) | None | RPC `leave_club` (assigned leaders blocked until leadership is removed). `remove_club_member` restricted to Admins only (`US-11` deferred). |
| **club_leaders** | Signed-in users (displayed on club detail page) | Admin RPC `assign_club_leader` | None | Admin RPC `remove_club_leader` |
| **club_announcements** | Club members, assigned club leaders, and admins | Assigned club leader of active club or admin (`author_id = auth.uid()`) | Assigned club leader of that club or admin | Assigned club leader of that club or admin |
| **study_groups** | Signed-in users (metadata & aggregate counts) | RPC `create_study_group` (future meeting time; club-linked requires active club membership) | Organizer or Admin (`update_study_group_details`: capacity >= current count) | Organizer or Admin `cancel_study_group`. No hard delete. |
| **study_group_members** | Group participants, organizer, and admins (counts public to signed-in users via RPC) | RPC `join_study_group` (atomic `FOR UPDATE` capacity check) | None | RPC `leave_study_group` (organizer cannot leave); Organizer/Admin `remove_study_group_member` (`US-10`) |

---

### Security Guarantees & Access Boundaries (`NFR-06`, `NFR-07`)
1. **Zero Anonymous Data Exposure**: `anon` holds no `SELECT` grants on `profiles`, `profile_courses`, `profile_interests`, `departments`, `clubs`, or `study_groups`, and no `EXECUTE` grants on application RPCs.
2. **Strict Profile Privacy**: Email addresses live exclusively in `auth.users` and are visible only to the authenticated owner via their own session on `/account`. Viewing `/profiles/:id` queries `public.profiles` + `profile_courses` + `profile_interests` and never exposes email or edit actions for other students.
3. **Atomic Self-Scoped Profile Writes**: `update_my_profile` accepts no target user ID parameter; it resolves `auth.uid()` internally inside a `SECURITY DEFINER` function (`search_path = ''`) and executes within a single transaction.
4. **Deferred `US-11` Enforcement at Database Boundary**: Migration `0005_phase1_scope_alignment.sql` removes `is_club_leader(club_id)` from both the `club_memberships` `SELECT` policy and `remove_club_member`, preventing ordinary club leaders from reading full member rosters or removing members via direct API requests while keeping `US-10` study-group organizer participant management intact.
