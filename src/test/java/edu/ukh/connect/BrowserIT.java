package edu.ukh.connect;

import static org.junit.jupiter.api.Assertions.assertEquals;

import edu.ukh.connect.identity.IdentityService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Explicit browser suite. DatabaseTest owns and closes the temporary Neon schema. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.address=127.0.0.1", "server.servlet.session.cookie.secure=false"})
class BrowserIT extends DatabaseTest {
    @LocalServerPort int port;

    private static final Path MAIL = Path.of("target", "browser-mail-" + UUID.randomUUID());
    @Autowired JdbcTemplate sql;
    @Autowired IdentityService identity;

    @DynamicPropertySource
    static void recovery(DynamicPropertyRegistry properties) {
        properties.add("ukh.recovery.outbox", MAIL::toString);
        properties.add("ukh.recovery.site", () -> "http://localhost");
    }

    @Test
    void realCampusWorkflows() throws Exception {
        String password = UUID.randomUUID().toString();
        identity.register("reviewer@example.test", password, "Test reviewer");
        sql.update("insert into administrators select user_id from accounts where email = 'reviewer@example.test'");
        Long actor = sql.queryForObject("select user_id from accounts where email = 'reviewer@example.test'", Long.class);
        Long club = sql.queryForObject("select club_id from clubs where name = 'UKH Movie Club'", Long.class);
        sql.update("insert into club_memberships(club_id,student_id) values (?,?)", club, actor);
        sql.update("insert into club_leaders(club_id,student_id) values (?,?)", club, actor);
        var runner = new ProcessBuilder("python3", "scripts/browser-test.py", Integer.toString(port));
        var env = runner.environment();
        env.clear();
        env.put("PATH", System.getenv("PATH"));
        env.put("HOME", Files.createDirectories(Path.of("target/browser-home")).toAbsolutePath().toString());
        for (String name : new String[]{
                "CHROMEDRIVER", "CHROME_BINARY", "BROWSER_PACKAGED",
                "BROWSER_SCREENSHOT_DIR", "BROWSER_METRICS_FILE"}) {
            if (System.getenv(name) != null) env.put(name, System.getenv(name));
        }
        env.put("BROWSER_FIXTURE_PASSWORD", password);
        env.put("BROWSER_FIXTURE_CLUB", club.toString());
        env.put("BROWSER_MAIL", MAIL.toAbsolutePath().toString());
        var log = Path.of("target", env.containsKey("BROWSER_PACKAGED")
                ? "browser-packaged.log" : "browser-vite.log");
        assertEquals(0, runner.redirectErrorStream(true).redirectOutput(log.toFile()).start().waitFor(),
                "See " + log + " for the failed UI assertion");
    }
}
