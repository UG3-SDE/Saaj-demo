package edu.ukh.connect.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ukh.connect.DatabaseTest;
import java.util.Map;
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
 * Integration tests verifying Flyway V5 lecture timetable migration and /api/schedules endpoints.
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
                        "displayName", "Timetable Student"))))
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
    void rejectsUnauthenticatedScheduleRequests() throws Exception {
        mvc.perform(get("/api/schedules/meta")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/schedules")).andExpect(status().isUnauthorized());
    }

    @Test
    void servesNormalizedV5TimetableMetaFiltersAndMyCourses() throws Exception {
        MockHttpSession session = registerAndLogin("sched", "198.51.100.88");

        // 1. Metadata returns all 10 UKH departments and 868 sessions from V5__lecture_schedules.sql
        JsonNode meta = json.readTree(mvc.perform(get("/api/schedules/meta").session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        assertEquals("AY26-27 Semester I (V-08)", meta.get("termLabel").asText());
        assertEquals(868, meta.get("totalSessions").asInt());
        assertEquals(10, meta.get("departments").size());
        assertEquals(6, meta.get("days").size());
        assertEquals("Sat", meta.get("days").get(0).asText());
        assertEquals("Thu", meta.get("days").get(5).asText());

        // 2. Filtering by department + day returns matching sessions in chronological order
        JsonNode cseSun = json.readTree(mvc.perform(get("/api/schedules")
                        .session(session)
                        .param("department", "CSE")
                        .param("day", "Sun"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        JsonNode items = cseSun.get("items");
        assertTrue(items.isArray() && items.size() > 0, "Expected CSE Sunday lectures");
        for (JsonNode item : items) {
            assertEquals("CSE", item.get("departmentCode").asText());
            assertEquals("Sun", item.get("day").asText());
            assertFalse(item.get("byAppointment").asBoolean());
        }

        // 3. Filtering by appointment returns flexible/thesis modules
        JsonNode appt = json.readTree(mvc.perform(get("/api/schedules")
                        .session(session)
                        .param("day", "appointment"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertEquals(30, appt.get("items").size());

        // 4. Invalid day filter is rejected with 400
        mvc.perform(get("/api/schedules")
                        .session(session)
                        .param("day", "Fri"))
                .andExpect(status().isBadRequest());

        // 5. Pick a real module code from CSE, add it to the student's profile courses, and verify mine=true
        String sampleModuleCode = items.get(0).get("moduleCode").asText();
        assertFalse(sampleModuleCode.isBlank());

        mvc.perform(put("/api/profiles/me")
                        .session(session)
                        .header("X-CSRF-TOKEN", csrf(session))
                        .contentType("application/json")
                        .content(json.writeValueAsString(Map.of(
                                "displayName", "Timetable Student",
                                "department", "Computer Science and Engineering",
                                "yearOfStudy", 3,
                                "courses", java.util.List.of(sampleModuleCode),
                                "interests", java.util.List.of("Systems")))))
                .andExpect(status().isOk());

        JsonNode mine = json.readTree(mvc.perform(get("/api/schedules")
                        .session(session)
                        .param("mine", "true"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        assertTrue(mine.get("items").size() >= 1, "Expected mine=true to match student profile course");
        boolean matched = false;
        for (JsonNode item : mine.get("items")) {
            if (sampleModuleCode.equals(item.get("moduleCode").asText())) {
                matched = true;
                break;
            }
        }
        assertTrue(matched, "Expected " + sampleModuleCode + " in personal timetable");
    }
}
