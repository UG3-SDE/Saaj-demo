package edu.ukh.connect.identity;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.ukh.connect.DatabaseTest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class IdentityIntegrationTest extends DatabaseTest {
    private static final Path MAIL = Path.of("target", "recovery-" + UUID.randomUUID());
    private static final String REGISTER = """
            {"email":"demo@example.test","displayName":"Demo Student","password":"demo-password-123"}
            """;
    private static final String LOGIN = """
            {"email":"demo@example.test","password":"demo-password-123"}
            """;

    @DynamicPropertySource
    static void configureSink(DynamicPropertyRegistry properties) {
        properties.add("ukh.recovery.outbox", MAIL::toString);
        properties.add("ukh.recovery.site", () -> "http://localhost:5173");
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate sql;

    private String csrf(MockHttpSession session) throws Exception {
        return json.readTree(mvc.perform(get("/api/auth/csrf").session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .get("token").asText();
    }

    @Test
    void sessionProfilePrivacyAndSingleUseRecovery() throws Exception {
        var browser = new MockHttpSession();
        mvc.perform(post("/api/auth/register").contentType("application/json").content(REGISTER))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/register").session(browser).header("X-CSRF-TOKEN", csrf(browser))
                .contentType("application/json").content(REGISTER)).andExpect(status().isCreated());
        mvc.perform(post("/api/auth/register").session(browser).header("X-CSRF-TOKEN", csrf(browser))
                .contentType("application/json").content(REGISTER)).andExpect(status().isConflict());
        String oldSession = browser.getId();
        var login = mvc.perform(post("/api/auth/login").session(browser).header("X-CSRF-TOKEN", csrf(browser))
                .contentType("application/json").content(LOGIN)).andExpect(status().isOk())
                .andExpect(jsonPath("$.admin").value(false)).andReturn();
        assertNotEquals(oldSession, browser.getId());
        String id = json.readTree(login.getResponse().getContentAsString()).get("id").asText();
        assertTrue(sql.queryForObject("select password_hash ~ '^\\$2' from accounts where user_id = ?",
                Boolean.class, Long.valueOf(id)));
        mvc.perform(get("/api/auth/session").session(browser)).andExpect(status().isOk());
        mvc.perform(get("/api/profiles/me").session(browser)).andExpect(jsonPath("$.email").value("demo@example.test"));
        mvc.perform(get("/api/profiles/" + id).session(browser)).andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(put("/api/profiles/me").session(browser).header("X-CSRF-TOKEN", csrf(browser))
                .contentType("application/json").content("""
                        {"displayName":"Updated","department":"Computing","yearOfStudy":3,
                        "courses":["Algorithms"],"interests":["Music"]}
                        """)).andExpect(status().isOk());
        mvc.perform(put("/api/profiles/me").session(browser).header("X-CSRF-TOKEN", csrf(browser))
                .contentType("application/json").content("""
                        {"id":"999","displayName":"Unauthorized","admin":true}
                        """)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/profiles/me").session(browser)).andExpect(jsonPath("$.profile.displayName").value("Updated"));

        var recovery = new MockHttpSession();
        mvc.perform(post("/api/auth/recovery").session(recovery).header("X-CSRF-TOKEN", csrf(recovery))
                .contentType("application/json").content("{\"email\":\"demo@example.test\"}"))
                .andExpect(status().isAccepted()).andExpect(content().string(""));
        String token = readResetToken();
        String newPassword = "{\"password\":\"new-demo-password-123\",\"token\":\"" + token + "\"}";
        mvc.perform(post("/api/auth/reset").session(recovery).header("X-CSRF-TOKEN", csrf(recovery))
                .contentType("application/json").content(newPassword)).andExpect(status().isNoContent());
        mvc.perform(post("/api/auth/reset").session(recovery).header("X-CSRF-TOKEN", csrf(recovery))
                .contentType("application/json").content(newPassword)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/auth/session").session(browser)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").session(recovery).header("X-CSRF-TOKEN", csrf(recovery))
                .contentType("application/json").content(LOGIN)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").session(recovery).header("X-CSRF-TOKEN", csrf(recovery))
                .contentType("application/json").content(LOGIN.replace("demo-password", "new-demo-password")))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/logout").session(recovery).header("X-CSRF-TOKEN", csrf(recovery)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/session")).andExpect(status().isUnauthorized());
        var expired = new MockHttpSession();
        mvc.perform(post("/api/auth/recovery").session(expired).header("X-CSRF-TOKEN", csrf(expired))
                .contentType("application/json").content("{\"email\":\"demo@example.test\"}"))
                .andExpect(status().isAccepted());
        String expiredToken = readResetToken();
        sql.update("update password_recovery set expires_at = now() - interval '1 second' where user_id = ?",
                Long.valueOf(id));
        mvc.perform(post("/api/auth/reset").session(expired).header("X-CSRF-TOKEN", csrf(expired))
                .contentType("application/json").content(newPassword.replace(token, expiredToken)))
                .andExpect(status().isBadRequest());

    }

    private String readResetToken() throws Exception {
        try (var messages = Files.list(MAIL)) {
            Path email = messages.findFirst().orElseThrow();
            String token = Files.readString(email).split("#token=")[1].strip();
            Files.delete(email);
            return token;
        } finally {
            Files.deleteIfExists(MAIL);
        }
    }

    @Test
    void rateLimitsAttemptsFromOneAddress() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String csrf = csrf(session);
        for (int attempt = 0; attempt < 5; attempt++) {
            mvc.perform(post("/api/auth/recovery").with(request -> {
                request.setRemoteAddr("192.0.2.10");
                return request;
            }).session(session).header("X-CSRF-TOKEN", csrf).contentType("application/json")
                    .content("{\"email\":\"missing@example.test\"}")).andExpect(status().isAccepted());
        }
        mvc.perform(post("/api/auth/recovery").with(request -> {
            request.setRemoteAddr("192.0.2.10");
            return request;
        }).session(session).header("X-CSRF-TOKEN", csrf).contentType("application/json")
                .content("{\"email\":\"missing@example.test\"}")).andExpect(status().isTooManyRequests());
    }
}
