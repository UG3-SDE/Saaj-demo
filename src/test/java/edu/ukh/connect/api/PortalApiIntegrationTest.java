package edu.ukh.connect.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ukh.connect.DatabaseTest;
import edu.ukh.connect.service.AdminService;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Full-stack HTTP + PostgreSQL 18 integration suite covering Phase 4 REST workflows
 * and server-side equivalents of the legacy hosted RLS security policies.
 */
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class PortalApiIntegrationTest extends DatabaseTest {

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate sql;

    private record Actor(String id, String email, MockHttpSession session) {}

    private String csrf(MockHttpSession session) throws Exception {
        return json.readTree(mvc.perform(get("/api/auth/csrf").session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .get("token").asText();
    }

    private Actor registerAndLogin(String tag, String ip) throws Exception {
        String email = tag + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.test";
        String password = "secure-password-123";
        String displayName = "Student " + tag;

        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/api/auth/register")
                .with(req -> {
                    req.setRemoteAddr(ip);
                    return req;
                })
                .session(session)
                .header("X-CSRF-TOKEN", csrf(session))
                .contentType("application/json")
                .content(json.writeValueAsString(java.util.Map.of(
                        "email", email,
                        "password", password,
                        "displayName", displayName
                ))))
                .andExpect(status().isCreated());

        var loginRes = mvc.perform(post("/api/auth/login")
                .with(req -> {
                    req.setRemoteAddr(ip);
                    return req;
                })
                .session(session)
                .header("X-CSRF-TOKEN", csrf(session))
                .contentType("application/json")
                .content(json.writeValueAsString(java.util.Map.of(
                        "email", email,
                        "password", password
                ))))
                .andExpect(status().isOk())
                .andReturn();

        String id = json.readTree(loginRes.getResponse().getContentAsString()).get("id").asText();
        return new Actor(id, email, session);
    }

    private void grantAdmin(Actor actor) {
        sql.update("insert into administrators(user_id) values (?) on conflict do nothing", Long.valueOf(actor.id()));
    }

    @Test
    void rejectsUnauthenticatedAndCsrfMissingRequestsAndPrivilegeEscalation() throws Exception {
        mvc.perform(get("/api/clubs")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/study-groups")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/dashboard")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/counts")).andExpect(status().isUnauthorized());

        Actor student = registerAndLogin("ordinary", "198.51.100.10");

        // Missing CSRF token on state-changing call
        mvc.perform(post("/api/clubs/1/join").session(student.session()))
                .andExpect(status().isForbidden());

        // Role escalation attempt during registration (US-01 AC3)
        MockHttpSession anon = new MockHttpSession();
        mvc.perform(post("/api/auth/register")
                .with(req -> {
                    req.setRemoteAddr("198.51.100.11");
                    return req;
                })
                .session(anon)
                .header("X-CSRF-TOKEN", csrf(anon))
                .contentType("application/json")
                .content("""
                        {"email":"escalate@example.test","password":"secure-password-123",
                         "displayName":"Attacker","admin":true}
                        """))
                .andExpect(status().isBadRequest());

        // Non-admin rejected across all admin endpoints (US-13 AC2, US-14 AC2)
        mvc.perform(get("/api/admin/counts").session(student.session())).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/students").session(student.session())).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/clubs").session(student.session())).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/moderation").session(student.session())).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/clubs").session(student.session())
                .header("X-CSRF-TOKEN", csrf(student.session()))
                .contentType("application/json")
                .content("""
                        {"name":"Fake Club","category":"Movie","shortDescription":"x","description":"Fake"}
                        """))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/clubs/1/archive").session(student.session())
                .header("X-CSRF-TOKEN", csrf(student.session())))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/clubs/1/leaders").session(student.session())
                .header("X-CSRF-TOKEN", csrf(student.session()))
                .contentType("application/json")
                .content("{\"studentId\":\"" + student.id() + "\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void clubsAnnouncementsDashboardAndAdminGovernanceEnforceScopedRulesAndPrivacy() throws Exception {
        Actor admin = registerAndLogin("admin", "198.51.100.20");
        grantAdmin(admin);
        Actor leaderA = registerAndLogin("leaderA", "198.51.100.21");
        Actor member = registerAndLogin("member", "198.51.100.22");
        Actor outsider = registerAndLogin("outsider", "198.51.100.23");

        // Admin creates two clubs and assigns leaderA to club A only
        JsonNode createdA = json.readTree(mvc.perform(post("/api/admin/clubs")
                .session(admin.session())
                .header("X-CSRF-TOKEN", csrf(admin.session()))
                .contentType("application/json")
                .content("""
                        {"name":"AI Research Society","category":"Engineering",
                         "shortDescription":"Applied ML workshops","description":"Weekly AI paper reading."}
                        """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        String clubAId = createdA.get("id").asText();

        JsonNode createdB = json.readTree(mvc.perform(post("/api/admin/clubs")
                .session(admin.session())
                .header("X-CSRF-TOKEN", csrf(admin.session()))
                .contentType("application/json")
                .content("""
                        {"name":"Cinema Critics","category":"Movie",
                         "shortDescription":"Film analysis","description":"Student screenings."}
                        """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        String clubBId = createdB.get("id").asText();

        mvc.perform(post("/api/admin/clubs/" + clubAId + "/leaders")
                .session(admin.session())
                .header("X-CSRF-TOKEN", csrf(admin.session()))
                .contentType("application/json")
                .content("{\"studentId\":\"" + leaderA.id() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(leaderA.id()));

        // Session role hint reflects leadership
        mvc.perform(get("/api/auth/session").session(leaderA.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.leader").value(true))
                .andExpect(jsonPath("$.admin").value(false));

        // US-05: Leader of Club A edits Club A description, denied on Club B
        mvc.perform(put("/api/clubs/" + clubAId + "/description")
                .session(leaderA.session())
                .header("X-CSRF-TOKEN", csrf(leaderA.session()))
                .contentType("application/json")
                .content("""
                        {"shortDescription":"Updated AI summary","description":"Updated AI full description."}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shortDescription").value("Updated AI summary"));

        mvc.perform(put("/api/clubs/" + clubBId + "/description")
                .session(leaderA.session())
                .header("X-CSRF-TOKEN", csrf(leaderA.session()))
                .contentType("application/json")
                .content("""
                        {"shortDescription":"Hijacked","description":"Should fail."}
                        """))
                .andExpect(status().isForbidden());

        // US-04: Member joins Club A; duplicate join rejected; leader blocked from leaving
        mvc.perform(post("/api/clubs/" + clubAId + "/join")
                .session(member.session())
                .header("X-CSRF-TOKEN", csrf(member.session())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.member").value(true))
                .andExpect(jsonPath("$.memberCount").value(2));

        mvc.perform(post("/api/clubs/" + clubAId + "/join")
                .session(member.session())
                .header("X-CSRF-TOKEN", csrf(member.session())))
                .andExpect(status().isConflict());

        mvc.perform(post("/api/clubs/" + clubAId + "/leave")
                .session(leaderA.session())
                .header("X-CSRF-TOKEN", csrf(leaderA.session())))
                .andExpect(status().isConflict());

        // Deferred US-11: no club member roster endpoint is exposed
        mvc.perform(get("/api/clubs/" + clubAId + "/members").session(leaderA.session()))
                .andExpect(status().isNotFound());

        // US-06: Author spoofing rejected; ordinary member cannot publish; leader publishes, edits, deletes
        mvc.perform(post("/api/clubs/" + clubAId + "/announcements")
                .session(leaderA.session())
                .header("X-CSRF-TOKEN", csrf(leaderA.session()))
                .contentType("application/json")
                .content("{\"title\":\"Spoof\",\"body\":\"Body\",\"authorId\":\"" + member.id() + "\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/clubs/" + clubAId + "/announcements")
                .session(member.session())
                .header("X-CSRF-TOKEN", csrf(member.session()))
                .contentType("application/json")
                .content("{\"title\":\"Member Post\",\"body\":\"Not allowed\"}"))
                .andExpect(status().isForbidden());

        JsonNode post1 = json.readTree(mvc.perform(post("/api/clubs/" + clubAId + "/announcements")
                .session(leaderA.session())
                .header("X-CSRF-TOKEN", csrf(leaderA.session()))
                .contentType("application/json")
                .content("{\"title\":\"Hackathon Kickoff\",\"body\":\"Saturday 10am in Auditorium.\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.authorId").value(leaderA.id()))
                .andReturn().getResponse().getContentAsString());
        String post1Id = post1.get("id").asText();

        JsonNode post2 = json.readTree(mvc.perform(post("/api/clubs/" + clubAId + "/announcements")
                .session(leaderA.session())
                .header("X-CSRF-TOKEN", csrf(leaderA.session()))
                .contentType("application/json")
                .content("{\"title\":\"Temporary Notice\",\"body\":\"Will be deleted.\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        String post2Id = post2.get("id").asText();

        // Outsider cannot read Club A announcements; joined member can read and sees it on dashboard
        mvc.perform(get("/api/clubs/" + clubAId + "/announcements").session(outsider.session()))
                .andExpect(status().isForbidden());

        String clubFeedBody = mvc.perform(get("/api/clubs/" + clubAId + "/announcements").session(member.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        assertFalse(clubFeedBody.contains("@"), "Club announcement feed must never leak student emails");

        String dashboardBody = mvc.perform(get("/api/dashboard").session(member.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.joinedClubs[0].id").value(clubAId))
                .andExpect(jsonPath("$.recentAnnouncements.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        assertFalse(dashboardBody.contains("@"), "Dashboard payload must never leak student emails");

        // Edit and permanent delete of post2 by leaderA (US-06 AC2)
        mvc.perform(put("/api/announcements/" + post2Id)
                .session(leaderA.session())
                .header("X-CSRF-TOKEN", csrf(leaderA.session()))
                .contentType("application/json")
                .content("{\"title\":\"Edited Notice\",\"body\":\"Updated content.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Edited Notice"));

        mvc.perform(delete("/api/announcements/" + post2Id)
                .session(leaderA.session())
                .header("X-CSRF-TOKEN", csrf(leaderA.session())))
                .andExpect(status().isNoContent());

        assertEquals(0, sql.queryForObject("select count(*) from announcements where announcement_id = ?",
                Integer.class, Long.valueOf(post2Id)));

        // US-14: Admin directly hides post1; hidden announcement disappears from feeds and locks against leader delete
        mvc.perform(post("/api/admin/announcements/" + post1Id + "/hide")
                .session(admin.session())
                .header("X-CSRF-TOKEN", csrf(admin.session()))
                .contentType("application/json")
                .content("{\"reason\":\"Off-topic promotional link\"}"))
                .andExpect(status().isOk());

        mvc.perform(get("/api/clubs/" + clubAId + "/announcements").session(member.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        mvc.perform(delete("/api/announcements/" + post1Id)
                .session(leaderA.session())
                .header("X-CSRF-TOKEN", csrf(leaderA.session())))
                .andExpect(status().isConflict());

        // US-03 AC2 & US-13: Archiving hides club from active discovery even for existing members, while preserving joined history
        mvc.perform(post("/api/admin/clubs/" + clubAId + "/archive")
                .session(admin.session())
                .header("X-CSRF-TOKEN", csrf(admin.session())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.archived").value(true));

        String activeClubsJson = mvc.perform(get("/api/clubs?scope=active&search=AI%20Research")
                .session(member.session()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertEquals(0, json.readTree(activeClubsJson).get("items").size());

        mvc.perform(get("/api/clubs?scope=joined").session(member.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(clubAId))
                .andExpect(jsonPath("$.items[0].archived").value(true));

        // Outsider cannot view archived club detail or join archived club
        mvc.perform(get("/api/clubs/" + clubAId).session(outsider.session()))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/clubs/" + clubAId + "/join")
                .session(outsider.session())
                .header("X-CSRF-TOKEN", csrf(outsider.session())))
                .andExpect(status().isConflict());

        // Restore club, revoke leaderA, verify leaderA can now leave
        mvc.perform(post("/api/admin/clubs/" + clubAId + "/restore")
                .session(admin.session())
                .header("X-CSRF-TOKEN", csrf(admin.session())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.archived").value(false));

        mvc.perform(delete("/api/admin/clubs/" + clubAId + "/leaders/" + leaderA.id())
                .session(admin.session())
                .header("X-CSRF-TOKEN", csrf(admin.session())))
                .andExpect(status().isNoContent());

        mvc.perform(post("/api/clubs/" + clubAId + "/leave")
                .session(leaderA.session())
                .header("X-CSRF-TOKEN", csrf(leaderA.session())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.member").value(false));

        // Pagination bounds check & admin student list privacy check
        mvc.perform(get("/api/clubs?page=-1&size=10").session(member.session()))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/clubs?page=0&size=101").session(member.session()))
                .andExpect(status().isBadRequest());

        String adminStudentsJson = mvc.perform(get("/api/admin/students").session(admin.session()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertFalse(adminStudentsJson.contains("@"), "Admin student lookup must not expose private emails");
    }

    @Test
    void studyGroupLifecycleRosterPrivacyClubEligibilityAndFiveWayConcurrentSeatClaim() throws Exception {
        Actor admin = registerAndLogin("grpAdmin", "198.51.100.30");
        grantAdmin(admin);
        Actor organizer = registerAndLogin("organizer", "198.51.100.31");
        Actor peerMember = registerAndLogin("peerMember", "198.51.100.32");
        Actor nonMember = registerAndLogin("nonMember", "198.51.100.33");

        mvc.perform(get("/api/study-groups").session(organizer.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray());
        mvc.perform(get("/api/study-groups").param("state", "upcoming").param("scope", "mine")
                .session(organizer.session())).andExpect(status().isOk());

        String futureIso = OffsetDateTime.now(AdminService.BAGHDAD_ZONE).plusDays(3).withNano(0).toString();
        String pastIso = OffsetDateTime.now(AdminService.BAGHDAD_ZONE).minusHours(2).withNano(0).toString();

        // US-07 AC2 & AC3: Reject past time, invalid capacity, and linking to a club the organizer has not joined
        mvc.perform(post("/api/study-groups")
                .session(organizer.session())
                .header("X-CSRF-TOKEN", csrf(organizer.session()))
                .contentType("application/json")
                .content(json.writeValueAsString(java.util.Map.of(
                        "title", "Past Session",
                        "topic", "CSE301",
                        "description", "",
                        "meetingAt", pastIso,
                        "location", "Room 101",
                        "capacity", 4
                ))))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/study-groups")
                .session(organizer.session())
                .header("X-CSRF-TOKEN", csrf(organizer.session()))
                .contentType("application/json")
                .content(json.writeValueAsString(java.util.Map.of(
                        "title", "Unauthorized Club Group",
                        "topic", "CSE301",
                        "description", "",
                        "meetingAt", futureIso,
                        "location", "Room 101",
                        "capacity", 4,
                        "clubId", "1"
                ))))
                .andExpect(status().isForbidden());

        // Organizer joins club 1, creates club-linked group (capacity 3)
        mvc.perform(post("/api/clubs/1/join")
                .session(organizer.session())
                .header("X-CSRF-TOKEN", csrf(organizer.session())))
                .andExpect(status().isOk());

        JsonNode createdClubGroup = json.readTree(mvc.perform(post("/api/study-groups")
                .session(organizer.session())
                .header("X-CSRF-TOKEN", csrf(organizer.session()))
                .contentType("application/json")
                .content(json.writeValueAsString(java.util.Map.of(
                        "title", "Cinematography Critique",
                        "topic", "FILM101",
                        "description", "Scene breakdown",
                        "meetingAt", futureIso,
                        "location", "Studio B",
                        "capacity", 3,
                        "clubId", "1"
                ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.memberCount").value(1))
                .andExpect(jsonPath("$.organizer").value(true))
                .andExpect(jsonPath("$.member").value(true))
                .andReturn().getResponse().getContentAsString());
        String clubGroupId = createdClubGroup.get("id").asText();
        assertTrue(createdClubGroup.get("meetingAt").asText().endsWith("+03:00"),
                "Timestamps must carry the Asia/Baghdad +03:00 offset");

        // Non-member of club 1 cannot join club-linked group (US-08 AC3) and cannot read participant roster (US-09 AC2, NFR-07)
        mvc.perform(post("/api/study-groups/" + clubGroupId + "/join")
                .session(nonMember.session())
                .header("X-CSRF-TOKEN", csrf(nonMember.session())))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/study-groups/" + clubGroupId + "/participants")
                .session(nonMember.session()))
                .andExpect(status().isForbidden());

        // Peer joins club 1, then joins study group -> can now view participant roster (zero emails)
        mvc.perform(post("/api/clubs/1/join")
                .session(peerMember.session())
                .header("X-CSRF-TOKEN", csrf(peerMember.session())))
                .andExpect(status().isOk());

        mvc.perform(post("/api/study-groups/" + clubGroupId + "/join")
                .session(peerMember.session())
                .header("X-CSRF-TOKEN", csrf(peerMember.session())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberCount").value(2));

        String rosterJson = mvc.perform(get("/api/study-groups/" + clubGroupId + "/participants")
                .session(peerMember.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        assertFalse(rosterJson.contains("@"), "Participant roster must never expose student emails");

        // US-10: Non-organizer cannot edit/remove/cancel; organizer cannot shrink below current count (2) or leave
        mvc.perform(put("/api/study-groups/" + clubGroupId)
                .session(peerMember.session())
                .header("X-CSRF-TOKEN", csrf(peerMember.session()))
                .contentType("application/json")
                .content(json.writeValueAsString(java.util.Map.of(
                        "title", "Hacked",
                        "topic", "FILM101",
                        "description", "",
                        "meetingAt", futureIso,
                        "location", "Room X",
                        "capacity", 4
                ))))
                .andExpect(status().isForbidden());

        mvc.perform(delete("/api/study-groups/" + clubGroupId + "/participants/" + organizer.id())
                .session(peerMember.session())
                .header("X-CSRF-TOKEN", csrf(peerMember.session())))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/study-groups/" + clubGroupId + "/leave")
                .session(organizer.session())
                .header("X-CSRF-TOKEN", csrf(organizer.session())))
                .andExpect(status().isConflict());

        // Organizer removes peerMember (US-10 AC4), freeing the seat, then admin moderates group (US-14)
        mvc.perform(delete("/api/study-groups/" + clubGroupId + "/participants/" + peerMember.id())
                .session(organizer.session())
                .header("X-CSRF-TOKEN", csrf(organizer.session())))
                .andExpect(status().isNoContent());

        mvc.perform(post("/api/admin/study-groups/" + clubGroupId + "/cancel")
                .session(admin.session())
                .header("X-CSRF-TOKEN", csrf(admin.session()))
                .contentType("application/json")
                .content("{\"reason\":\"Duplicate room booking\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mvc.perform(post("/api/study-groups/" + clubGroupId + "/join")
                .session(peerMember.session())
                .header("X-CSRF-TOKEN", csrf(peerMember.session())))
                .andExpect(status().isConflict());

        // US-08 AC2 & NFR-02: Five simultaneous HTTP join requests competing for the final seat (capacity = 2)
        JsonNode raceGroup = json.readTree(mvc.perform(post("/api/study-groups")
                .session(organizer.session())
                .header("X-CSRF-TOKEN", csrf(organizer.session()))
                .contentType("application/json")
                .content(json.writeValueAsString(java.util.Map.of(
                        "title", "Algorithms Final Seat Sprint",
                        "topic", "CSE204",
                        "description", "Concurrency verification",
                        "meetingAt", futureIso,
                        "location", "Library Study Room 1",
                        "capacity", 2
                ))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        String raceGroupId = raceGroup.get("id").asText();

        int competitors = 5;
        record PreparedCompetitor(Actor actor, String csrfToken) {}
        List<PreparedCompetitor> prepared = new ArrayList<>();
        for (int i = 0; i < competitors; i++) {
            Actor contender = registerAndLogin("race" + i, "198.51.100." + (50 + i));
            prepared.add(new PreparedCompetitor(contender, csrf(contender.session())));
        }

        CyclicBarrier barrier = new CyclicBarrier(competitors);
        List<Future<Integer>> statuses = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(competitors)) {
            for (PreparedCompetitor contender : prepared) {
                statuses.add(pool.submit(() -> {
                    barrier.await(10, TimeUnit.SECONDS);
                    return mvc.perform(post("/api/study-groups/" + raceGroupId + "/join")
                                    .session(contender.actor().session())
                                    .header("X-CSRF-TOKEN", contender.csrfToken()))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                }));
            }

            int okCount = 0;
            int conflictCount = 0;
            for (Future<Integer> statusFuture : statuses) {
                int code = statusFuture.get(20, TimeUnit.SECONDS);
                if (code == 200) {
                    okCount++;
                } else if (code == 409) {
                    conflictCount++;
                }
            }
            assertEquals(1, okCount, "Exactly one concurrent HTTP join must succeed");
            assertEquals(4, conflictCount, "The remaining four concurrent HTTP joins must be rejected with 409");
        }

        assertEquals(2, sql.queryForObject("select count(*) from group_participants where group_id = ?",
                Integer.class, Long.valueOf(raceGroupId)));
    }
}
