package edu.ukh.connect.identity;

import edu.ukh.connect.model.Student;
import edu.ukh.connect.repository.UserRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

/** Manages credentials separately from the student profile. */
@Service
public class IdentityService {
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final SecureRandom RANDOM = new SecureRandom();

    record Credential(Long id, String hash, long version) {}
    record RecoveryNotice(String recipient, String token) {}
    public record SessionIdentity(Long id, long version) implements java.io.Serializable {}

    private final UserRepository users;
    private final JdbcTemplate sql;
    private final PasswordEncoder encoder;
    private final ApplicationEventPublisher events;
    private final String outbox;
    private final String site;
    private final String missingAccountHash;

    IdentityService(UserRepository users, JdbcTemplate sql, PasswordEncoder encoder,
            ApplicationEventPublisher events, @Value("${ukh.recovery.outbox:}") String outbox,
            @Value("${ukh.recovery.site:}") String site) {
        this.users = users;
        this.sql = sql;
        this.encoder = encoder;
        this.events = events;
        this.outbox = outbox;
        this.site = site;
        missingAccountHash = encoder.encode(randomToken());
    }

    static String normalizeEmail(String value) {
        if (value == null || value.length() > 254 || !EMAIL.matcher(value.trim()).matches()) {
            throw new IllegalArgumentException("Enter a valid email address.");
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static void validatePassword(String password) {
        if (password == null || password.length() < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Use at least 8 characters and at most 72 UTF-8 bytes.");
        }
    }

    /** Creates a student and sign-in credentials in the same transaction. */
    @Transactional
    public void register(String email, String password, String name) {
        validatePassword(password);
        Student student = users.saveAndFlush(new Student(name, "Undeclared", 1, List.of(), List.of()));
        sql.update("update accounts set email = ?, password_hash = ? where user_id = ?",
                email, encoder.encode(password), student.getUserId());
    }

    /** Returns session identity only after password verification. */
    public SessionIdentity authenticate(String email, String password) {
        if (password == null || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BadCredentialsException("Invalid email or password.");
        }
        var account = sql.query("""
                select user_id, password_hash, credential_version from accounts where lower(email) = ?
                """, (rs, row) -> new Credential(rs.getLong(1), rs.getString(2), rs.getLong(3)), email)
                .stream().findFirst();
        boolean matches = encoder.matches(password, account.map(Credential::hash).orElse(missingAccountHash));
        if (!matches || account.isEmpty()) {
            throw new BadCredentialsException("Invalid email or password.");
        }
        Credential credential = account.get();
        return new SessionIdentity(credential.id(), credential.version());
    }

    /** Gets the signed-in user's private email. */
    String accountEmail(Long userId) {
        return sql.queryForObject("select email from accounts where user_id = ?", String.class, userId);
    }

    /** Checks whether a password reset invalidated this session. */
    boolean current(SessionIdentity identity) {
        return Boolean.TRUE.equals(sql.queryForObject("""
                select exists(select from accounts where user_id = ? and credential_version = ?)
                """, Boolean.class, identity.id(), identity.version()));
    }

    /** Replaces previous reset requests and sends only to the configured development sink. */
    @Transactional
    public void requestRecovery(String email) {
        if (outbox.isBlank()) {
            return;
        }
        String token = randomToken();
        if (sql.update("""
                insert into password_recovery(user_id, token_digest, expires_at)
                select user_id, ?, now() + interval '20 minutes' from accounts where lower(email) = ?
                on conflict (user_id) do update
                    set token_digest = excluded.token_digest, expires_at = excluded.expires_at
                """, digest(token), email) == 1) {
            events.publishEvent(new RecoveryNotice(email, token));
        }
    }

    /** Consumes an unexpired token once and invalidates existing sessions on password change. */
    @Transactional
    public void resetPassword(String token, String password) {
        validatePassword(password);
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) {
            throw new IllegalArgumentException("Reset link is invalid or expired.");
        }
        var ids = sql.query("""
                delete from password_recovery where token_digest = ? and expires_at > now() returning user_id
                """, (rs, row) -> rs.getLong(1), digest(token));
        if (ids.isEmpty()) {
            throw new IllegalArgumentException("Reset link is invalid or expired.");
        }
        sql.update("""
                update accounts set password_hash = ?, credential_version = credential_version + 1 where user_id = ?
                """, encoder.encode(password), ids.getFirst());
    }

    @TransactionalEventListener
    void deliverDevelopmentMail(RecoveryNotice message) {
        try {
            Path directory = Path.of(outbox);
            Files.createDirectories(directory, PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rwx------")));
            Path mail = Files.createTempFile(directory, "password-reset-", ".eml",
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            Files.writeString(mail, "To: " + message.recipient() + "\nSubject: UKH Connect password reset\n\n"
                    + site + "/update-password#token=" + message.token() + "\n");
        } catch (IOException e) {
            LoggerFactory.getLogger(IdentityService.class).warn("Unable to write password recovery to the development outbox.");
        }
    }

    private static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String digest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
