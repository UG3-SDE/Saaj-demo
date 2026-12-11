package edu.ukh.connect.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ukh.connect.DatabaseTest;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration tests verifying Flyway V5/V6 lecture timetable migrations, unrestricted university-wide
 * browsing, multi-page pagination, account-scoped preferences, and cohort-aware My Courses matching.
 */
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class ScheduleApiIntegrationTest extends DatabaseTest {

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;

    private String csrf(MockHttpSession session) throws Exception {
        return json.readTree(mvc.perform(get("/api/auth/csrf").session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .get("token").asText();
    }

    private MockHttpSession registerAndLogin(String tag, String ip) throws Exception {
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
                        "displayName", "Timetable Student " + tag))))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/auth/login")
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
                .andExpect(status().isOk());

        return session;
    }

    @Test
    void rejectsUnauthenticatedScheduleAndPreferenceRequests() throws Exception {
        mvc.perform(get("/api/schedules/meta")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/schedules")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/schedules/preferences")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/schedules/rooms/free")).andExpect(status().isUnauthorized());
    }

    @Test
    void computesFreeAndOccupiedCampusRoomsForRequestedDayAndTime() throws Exception {
        MockHttpSession session = registerAndLogin("rooms", "198.51.100.91");

        // Sunday 09:30 has active lectures and free classrooms across all 47 distinct campus rooms
        JsonNode res = json.readTree(mvc.perform(get("/api/schedules/rooms/free")
                        .session(session)
                        .param("day", "Sun")
                        .param("time", "09:30"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        assertEquals("Sun", res.get("day").asText());
        assertEquals("09:30", res.get("time").asText());
        assertEquals(47, res.get("rooms").size());
        assertEquals(47, res.get("freeCount").asInt() + res.get("occupiedCount").asInt());
        assertTrue(res.get("freeCount").asInt() > 0, "Expected free rooms on Sunday 09:30");
        assertTrue(res.get("occupiedCount").asInt() > 0, "Expected occupied rooms on Sunday 09:30");

        // Invalid day or malformed time is rejected with 400
        mvc.perform(get("/api/schedules/rooms/free").session(session).param("day", "Fri"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/schedules/rooms/free").session(session).param("day", "Sun").param("time", "99:99"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void servesMetaTermConfigCompleteMultiPageCseAndUnrestrictedCrossDeptBrowsing() throws Exception {
        MockHttpSession session = registerAndLogin("browse", "198.51.100.88");

        // 1. Metadata returns all 10 UKH departments, 868 sessions, and V6 academic_terms config
        JsonNode meta = json.readTree(mvc.perform(get("/api/schedules/meta").session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        assertEquals("AY26-27 Semester I (V-08)", meta.get("termLabel").asText());
        assertEquals("AY26-27-S1-V08", meta.get("term").get("code").asText());
        assertEquals("2026-2027", meta.get("term").get("academicYear").asText());
        assertTrue(meta.get("term").get("datesConfigured").asBoolean());
        assertEquals("2026-09-27", meta.get("term").get("startsOn").asText());
        assertEquals("2026-12-24", meta.get("term").get("endsOn").asText());
        assertEquals(7, meta.get("term").get("holidays").size());
        assertEquals(868, meta.get("totalSessions").asInt());
        assertEquals(10, meta.get("departments").size());
        assertEquals(6, meta.get("days").size());
        assertEquals("Sat", meta.get("days").get(0).asText());
        assertEquals("Thu", meta.get("days").get(5).asText());

        // 2. Multi-page pagination retrieves all 250 CSE sessions without duplicates
        JsonNode page0 = json.readTree(mvc.perform(get("/api/schedules")
                        .session(session)
                        .param("department", "CSE")
                        .param("page", "0")
                        .param("size", "200"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertEquals(200, page0.get("items").size());
        assertTrue(page0.get("hasMore").asBoolean());

        JsonNode page1 = json.readTree(mvc.perform(get("/api/schedules")
                        .session(session)
                        .param("department", "CSE")
                        .param("page", "1")
                        .param("size", "200"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertEquals(50, page1.get("items").size());
        assertFalse(page1.get("hasMore").asBoolean());

        Set<String> seenIds = new HashSet<>();
        page0.get("items").forEach(n -> seenIds.add(n.get("id").asText()));
        page1.get("items").forEach(n -> seenIds.add(n.get("id").asText()));
        assertEquals(250, seenIds.size(), "Expected 250 distinct CSE sessions across pages");

        // 3. Unrestricted cross-department browsing (e.g., LAW and appointment filter)
        JsonNode law = json.readTree(mvc.perform(get("/api/schedules")
                        .session(session)
                        .param("department", "LAW"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertEquals(30, law.get("items").size());

        JsonNode appt = json.readTree(mvc.perform(get("/api/schedules")
                        .session(session)
                        .param("day", "appointment"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertEquals(30, appt.get("items").size());

        // 4. Invalid day filter is rejected with 400
        mvc.perform(get("/api/schedules").session(session).param("day", "Fri"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void scopesMyCoursesToPersonalCohortIsolatesAccountsAndSupportsPinnedSessions() throws Exception {
        MockHttpSession studentA = registerAndLogin("studentA", "198.51.100.89");
        MockHttpSession studentB = registerAndLogin("studentB", "198.51.100.90");

        // Invalid cohort preference is rejected with 400
        mvc.perform(put("/api/schedules/preferences")
                        .session(studentA)
                        .header("X-CSRF-TOKEN", csrf(studentA))
                        .contentType("application/json")
                        .content(json.writeValueAsString(Map.of(
                                "department", "NOPE",
                                "level", "",
                                "major", ""))))
                .andExpect(status().isBadRequest());

        // Student A saves AES / UGI / S1 as personal cohort
        JsonNode savedA = json.readTree(mvc.perform(put("/api/schedules/preferences")
                        .session(studentA)
                        .header("X-CSRF-TOKEN", csrf(studentA))
                        .contentType("application/json")
                        .content(json.writeValueAsString(Map.of(
                                "department", "AES",
                                "level", "UGI",
                                "major", "S1"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertEquals("AES", savedA.get("department").asText());
        assertEquals("UGI", savedA.get("level").asText());
        assertEquals("S1", savedA.get("major").asText());
        assertFalse(savedA.get("outdated").asBoolean());

        // Student B does NOT inherit Student A's saved preferences
        JsonNode prefB = json.readTree(mvc.perform(get("/api/schedules/preferences").session(studentB))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertEquals("", prefB.get("department").asText());

        // Student A enrolls in multi-section AES103 (appears in AES S1, AES S2, IND A, IND B) + cross-dept LAW101
        JsonNode lawSample = json.readTree(mvc.perform(get("/api/schedules")
                        .session(studentA)
                        .param("department", "LAW")
                        .param("size", "5"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("items").get(0);
        String lawModuleCode = lawSample.get("moduleCode").asText();

        mvc.perform(put("/api/profiles/me")
                        .session(studentA)
                        .header("X-CSRF-TOKEN", csrf(studentA))
                        .contentType("application/json")
                        .content(json.writeValueAsString(Map.of(
                                "displayName", "Timetable Student A",
                                "department", "Architectural Engineering",
                                "yearOfStudy", 1,
                                "courses", List.of("AES103", lawModuleCode),
                                "interests", List.of("Design")))))
                .andExpect(status().isOk());

        // My Courses returns ONLY AES UGI S1 for AES103 (not S2 or IND!), plus the cross-dept LAW elective
        JsonNode mineA = json.readTree(mvc.perform(get("/api/schedules")
                        .session(studentA)
                        .param("mine", "true"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        boolean sawAesS1 = false;
        boolean sawLawElective = false;
        for (JsonNode item : mineA.get("items")) {
            if ("AES103".equals(item.get("moduleCode").asText())) {
                assertEquals("AES", item.get("departmentCode").asText());
                assertEquals("UGI", item.get("level").asText());
                assertEquals("S1", item.get("major").asText(), "Must not include other sections of AES103");
                sawAesS1 = true;
            }
            if (lawModuleCode.equals(item.get("moduleCode").asText())) {
                sawLawElective = true;
            }
        }
        assertTrue(sawAesS1, "Expected AES103 for saved cohort AES/UGI/S1");
        assertTrue(sawLawElective, "Expected cross-department elective " + lawModuleCode + " to remain visible");

        // Student A clears preferences cleanly
        mvc.perform(delete("/api/schedules/preferences")
                        .session(studentA)
                        .header("X-CSRF-TOKEN", csrf(studentA)))
                .andExpect(status().isNoContent());

        JsonNode clearedA = json.readTree(mvc.perform(get("/api/schedules/preferences").session(studentA))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertEquals("", clearedA.get("department").asText());
    }
}
