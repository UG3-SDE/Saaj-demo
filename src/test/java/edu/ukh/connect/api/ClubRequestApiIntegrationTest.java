package edu.ukh.connect.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ukh.connect.DatabaseTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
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
 * Integration tests verifying Flyway V7 and US-11 club creation proposal/approval workflows.
 */
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class ClubRequestApiIntegrationTest extends DatabaseTest {

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate sql;
    @Autowired private ClubRequestService clubRequestService;

    private record Actor(String id, MockHttpSession session) {}

    private String csrf(MockHttpSession session) throws Exception {
        return json.readTree(mvc.perform(get("/api/auth/csrf").session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .get("token").asText();
    }

    private Actor registerAndLogin(String tag, String ip) throws Exception {
        String email = tag + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.test";
        String password = "secure-password-123";
        MockHttpSession session = new MockHttpSession();

        mvc.perform(post("/api/auth/register")
                .with(req -> {
                    req.setRemoteAddr(ip);
                    return req;
                })
                .session(session)
                .header("X-CSRF-TOKEN", csrf(session))
                .contentType("application/json")
                .content(json.writeValueAsString(Map.of(
                        "email", email,
                        "password", password,
                        "displayName", "User " + tag))))
                .andExpect(status().isCreated());

        var login = mvc.perform(post("/api/auth/login")
                .with(req -> {
                    req.setRemoteAddr(ip);
                    return req;
                })
                .session(session)
                .header("X-CSRF-TOKEN", csrf(session))
                .contentType("application/json")
                .content(json.writeValueAsString(Map.of(
                        "email", email,
                        "password", password))))
                .andExpect(status().isOk())
                .andReturn();

        String id = json.readTree(login.getResponse().getContentAsString()).get("id").asText();
        return new Actor(id, session);
    }

    @Test
    void studentProposesClubAdminApprovesAndAssignsFoundingLeaderAndRejectsWithReason() throws Exception {
        Actor student = registerAndLogin("founder", "198.51.100.92");
        Actor admin = registerAndLogin("govadmin", "198.51.100.93");
        sql.update("insert into administrators(user_id) values (?) on conflict do nothing", Long.valueOf(admin.id()));

        // Non-admin cannot view or approve admin club requests
        mvc.perform(get("/api/admin/club-requests").session(student.session()))
                .andExpect(status().isForbidden());

        // Student submits a new club proposal
        String clubName = "UKH Quantum Computing " + UUID.randomUUID().toString().substring(0, 6);
        JsonNode created = json.readTree(mvc.perform(post("/api/club-requests")
                        .session(student.session())
                        .header("X-CSRF-TOKEN", csrf(student.session()))
                        .contentType("application/json")
                        .content(json.writeValueAsString(Map.of(
                                "name", clubName,
                                "category", "Technology",
                                "shortDescription", "Quantum algorithms study",
                                "description", "Weekly workshops on quantum circuits and Qiskit."))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());

        String reqId = created.get("id").asText();
        assertEquals("PENDING", created.get("status").asText());

        // Duplicate pending proposal name is rejected with 409
        mvc.perform(post("/api/club-requests")
                        .session(student.session())
                        .header("X-CSRF-TOKEN", csrf(student.session()))
                        .contentType("application/json")
                        .content(json.writeValueAsString(Map.of(
                                "name", clubName,
                                "category", "Technology",
                                "shortDescription", "Dup",
                                "description", "Duplicate name test."))))
                .andExpect(status().isConflict());

        // Admin approves proposal -> creates active club and assigns student as leader
        JsonNode approved = json.readTree(mvc.perform(post("/api/admin/club-requests/" + reqId + "/approve")
                        .session(admin.session())
                        .header("X-CSRF-TOKEN", csrf(admin.session()))
                        .contentType("application/json")
                        .content(json.writeValueAsString(Map.of("reason", "Approved for AY26-27"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        assertEquals("APPROVED", approved.get("status").asText());
        assertEquals(admin.id(), approved.get("reviewedBy").asText());
        assertEquals("User govadmin", approved.get("reviewerName").asText());
        assertNotNull(approved.get("createdClubId"));
        String newClubId = approved.get("createdClubId").asText();

        // Verify the created club exists and student is now its leader (with deliberately distinct IDs)
        assertNotEquals(student.id(), newClubId, "Test must verify distinct studentId and clubId");
        JsonNode clubDetail = json.readTree(mvc.perform(get("/api/clubs/" + newClubId)
                        .session(student.session()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertEquals(clubName, clubDetail.get("name").asText());
        assertTrue(clubDetail.get("member").asBoolean());
        assertTrue(clubDetail.get("leader").asBoolean());
        assertEquals(1, clubDetail.get("memberCount").asInt());

        // Verify approval created membership ONLY in the newly created club (zero unrelated memberships)
        Integer studentClubCount = sql.queryForObject(
                "select count(*) from club_memberships where student_id = ?",
                Integer.class, Long.valueOf(student.id()));
        assertEquals(1, studentClubCount, "Founding student should belong only to the newly created club");
        Integer createdClubMemberCount = sql.queryForObject(
                "select count(*) from club_memberships where club_id = ?",
                Integer.class, Long.valueOf(newClubId));
        assertEquals(1, createdClubMemberCount, "Created club should have only the founding student as member");

        // Second proposal rejected with required reason
        JsonNode second = json.readTree(mvc.perform(post("/api/club-requests")
                        .session(student.session())
                        .header("X-CSRF-TOKEN", csrf(student.session()))
                        .contentType("application/json")
                        .content(json.writeValueAsString(Map.of(
                                "name", "Temp Proposal " + UUID.randomUUID().toString().substring(0, 6),
                                "category", "Other",
                                "shortDescription", "Short",
                                "description", "Testing rejection workflow."))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());

        JsonNode rejected = json.readTree(mvc.perform(post("/api/admin/club-requests/" + second.get("id").asText() + "/reject")
                        .session(admin.session())
                        .header("X-CSRF-TOKEN", csrf(admin.session()))
                        .contentType("application/json")
                        .content(json.writeValueAsString(Map.of("reason", "Overlaps with existing club"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertEquals("REJECTED", rejected.get("status").asText());
        assertEquals("Overlaps with existing club", rejected.get("reviewNote").asText());
        assertEquals(admin.id(), rejected.get("reviewedBy").asText());
    }

    @Test
    void concurrentApproveAndRejectAreAtomicAndNeverCreateDuplicateClubs() throws Exception {
        Actor student = registerAndLogin("race-student", "198.51.100.94");
        Actor admin1 = registerAndLogin("race-admin1", "198.51.100.95");
        Actor admin2 = registerAndLogin("race-admin2", "198.51.100.96");
        sql.update("insert into administrators(user_id) values (?) on conflict do nothing", Long.valueOf(admin1.id()));
        sql.update("insert into administrators(user_id) values (?) on conflict do nothing", Long.valueOf(admin2.id()));

        // 1. Concurrent approve + approve on the same pending proposal
        String name1 = "Concurrent Club A " + UUID.randomUUID().toString().substring(0, 6);
        var req1 = clubRequestService.submitRequest(
                Long.valueOf(student.id()), name1, "Technology", "Race test", "Testing double approval lock.");
        Long req1Id = Long.valueOf(req1.id());

        int[] doubleApprove = runConcurrentPair(
                () -> clubRequestService.approve(Long.valueOf(admin1.id()), req1Id, "Admin 1 approves"),
                () -> clubRequestService.approve(Long.valueOf(admin2.id()), req1Id, "Admin 2 approves"));
        assertEquals(1, doubleApprove[0], "Exactly one concurrent approve must succeed");
        assertEquals(1, doubleApprove[1], "The losing concurrent approve must fail cleanly");

        Integer clubCount1 = sql.queryForObject(
                "select count(*) from clubs where lower(trim(name)) = lower(?)", Integer.class, name1);
        assertEquals(1, clubCount1, "Must create exactly one club under concurrent approvals");

        // 2. Concurrent approve + reject on the same pending proposal
        String name2 = "Concurrent Club B " + UUID.randomUUID().toString().substring(0, 6);
        var req2 = clubRequestService.submitRequest(
                Long.valueOf(student.id()), name2, "Academic", "Race test 2", "Testing approve vs reject lock.");
        Long req2Id = Long.valueOf(req2.id());

        int[] approveVsReject = runConcurrentPair(
                () -> clubRequestService.approve(Long.valueOf(admin1.id()), req2Id, "Approved"),
                () -> clubRequestService.reject(Long.valueOf(admin2.id()), req2Id, "Rejected"));
        assertEquals(1, approveVsReject[0], "Exactly one of concurrent approve/reject must succeed");
        assertEquals(1, approveVsReject[1], "The losing operation must fail cleanly");

        String finalStatus = sql.queryForObject(
                "select status from club_creation_requests where request_id = ?", String.class, req2Id);
        Integer clubCount2 = sql.queryForObject(
                "select count(*) from clubs where lower(trim(name)) = lower(?)", Integer.class, name2);
        if ("APPROVED".equals(finalStatus)) {
            assertEquals(1, clubCount2);
        } else {
            assertEquals("REJECTED", finalStatus);
            assertEquals(0, clubCount2, "Rejected proposal must leave zero clubs");
        }

        // 3. Concurrent duplicate submissions with the same club name
        String dupName = "Concurrent Dup " + UUID.randomUUID().toString().substring(0, 6);
        int[] dupSubmit = runConcurrentPair(
                () -> clubRequestService.submitRequest(Long.valueOf(student.id()), dupName, "Sports", "", "Desc 1"),
                () -> clubRequestService.submitRequest(Long.valueOf(student.id()), dupName, "Sports", "", "Desc 2"));
        assertEquals(1, dupSubmit[0], "Exactly one concurrent submission with same name must succeed");
        assertEquals(1, dupSubmit[1], "Duplicate concurrent submission must be rejected");
    }

    @Test
    void nonStudentAdministratorCannotSubmitOrListStudentClubProposals() throws Exception {
        Actor pureAdmin = registerAndLogin("pure-admin", "198.51.100.97");
        Long adminId = Long.valueOf(pureAdmin.id());
        sql.update("delete from students where user_id = ?", adminId);
        sql.update("insert into administrators(user_id) values (?) on conflict do nothing", adminId);

        // Non-student account is rejected with 403 Forbidden when submitting a student club proposal
        mvc.perform(post("/api/club-requests")
                        .session(pureAdmin.session())
                        .header("X-CSRF-TOKEN", csrf(pureAdmin.session()))
                        .contentType("application/json")
                        .content(json.writeValueAsString(Map.of(
                                "name", "Admin Attempt Club " + UUID.randomUUID().toString().substring(0, 6),
                                "category", "Technology",
                                "shortDescription", "Should be forbidden",
                                "description", "Pure admin accounts cannot submit student proposals."))))
                .andExpect(status().isForbidden());

        // Non-student account is also rejected on /api/club-requests/mine
        mvc.perform(get("/api/club-requests/mine").session(pureAdmin.session()))
                .andExpect(status().isForbidden());

        // Pure administrator still retains access to the administrator review queue
        mvc.perform(get("/api/admin/club-requests").session(pureAdmin.session()))
                .andExpect(status().isOk());
    }

    private int[] runConcurrentPair(Callable<?> first, Callable<?> second) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> futures = List.of(
                    pool.submit(() -> {
                        ready.countDown();
                        start.await(10, TimeUnit.SECONDS);
                        try {
                            first.call();
                            return true;
                        } catch (IllegalStateException ex) {
                            return false;
                        }
                    }),
                    pool.submit(() -> {
                        ready.countDown();
                        start.await(10, TimeUnit.SECONDS);
                        try {
                            second.call();
                            return true;
                        } catch (IllegalStateException ex) {
                            return false;
                        }
                    }));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            int succeeded = 0;
            int rejected = 0;
            for (Future<Boolean> f : futures) {
                if (f.get(30, TimeUnit.SECONDS)) {
                    succeeded++;
                } else {
                    rejected++;
                }
            }
            return new int[] {succeeded, rejected};
        } finally {
            pool.shutdownNow();
        }
    }
}
