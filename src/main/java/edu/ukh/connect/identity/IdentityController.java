package edu.ukh.connect.identity;

import edu.ukh.connect.model.Student;
import edu.ukh.connect.model.Student.PublicProfile;
import edu.ukh.connect.repository.UserRepository;
import edu.ukh.connect.service.AdminService;
import edu.ukh.connect.service.ClubService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** REST endpoints for account lifecycle and authenticated student profiles. */
@RestController
@RequestMapping("/api")
class IdentityController {
    record Register(String email, String password, String displayName) {}
    record Login(String email, String password) {}
    record Recovery(String email) {}
    record Reset(String token, String password) {}
    record Edit(String displayName, String department, Integer yearOfStudy,
                List<String> courses, List<String> interests) {}
    record PrivateProfile(PublicProfile profile, String email) {}
    record Session(String id, String displayName, boolean admin, boolean leader) {}

    private final IdentityService identities;
    private final UserRepository users;
    private final AdminService admins;
    private final ClubService clubs;
    private final AuthenticationLimits limits;
    private final HttpSessionSecurityContextRepository contexts;
    private final HttpSessionCsrfTokenRepository csrfTokens;

    IdentityController(IdentityService identities, UserRepository users, AdminService admins,
            ClubService clubs, AuthenticationLimits limits, HttpSessionSecurityContextRepository contexts,
            HttpSessionCsrfTokenRepository csrfTokens) {
        this.identities = identities;
        this.users = users;
        this.admins = admins;
        this.clubs = clubs;
        this.limits = limits;
        this.contexts = contexts;
        this.csrfTokens = csrfTokens;
    }

    @GetMapping("/auth/csrf")
    CsrfToken csrf(CsrfToken token) {
        return token;
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    void register(@RequestBody Register input, HttpServletRequest request) {
        limit(request, "registration", 8);
        try {
            identities.register(IdentityService.normalizeEmail(input.email()), input.password(), input.displayName());
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account already uses this email.");
        }
    }

    @PostMapping("/auth/login")
    Session login(@RequestBody Login input, HttpServletRequest request, HttpServletResponse response) {
        limit(request, "login", 12);
        var principal = identities.authenticate(IdentityService.normalizeEmail(input.email()), input.password());
        Session details = session(principal);
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        csrfTokens.saveToken(null, request, response);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        return details;
    }

    @GetMapping("/auth/session")
    Session session(@AuthenticationPrincipal IdentityService.SessionIdentity principal) {
        var user = users.findById(principal.id()).orElseThrow();
        return new Session(principal.id().toString(), user.getDisplayName(), admins.isAdmin(principal.id()),
                !clubs.getLedClubs(principal.id()).isEmpty());
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request) {
        request.getSession().invalidate();
        SecurityContextHolder.clearContext();
    }

    @PostMapping("/auth/recovery")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void recovery(@RequestBody Recovery input, HttpServletRequest request) {
        limit(request, "recovery", 5);
        identities.requestRecovery(IdentityService.normalizeEmail(input.email()));
    }

    @PostMapping("/auth/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@RequestBody Reset input, HttpServletRequest request) {
        limit(request, "reset", 8);
        identities.resetPassword(input.token(), input.password());
    }

    @GetMapping("/profiles/me")
    PrivateProfile ownProfile(@AuthenticationPrincipal IdentityService.SessionIdentity principal) {
        return new PrivateProfile(student(principal.id()).toPublicProfile(), identities.accountEmail(principal.id()));
    }

    @GetMapping("/profiles/{id}")
    PublicProfile peerProfile(@PathVariable Long id) {
        return student(id).toPublicProfile();
    }

    @PutMapping("/profiles/me")
    @Transactional
    PublicProfile edit(@AuthenticationPrincipal IdentityService.SessionIdentity principal, @RequestBody Edit input) {
        Student student = student(principal.id());
        student.updateProfile(input.displayName(), input.department(), input.yearOfStudy(),
                input.courses(), input.interests());
        return student.toPublicProfile();
    }

    private Student student(Long id) {
        return users.findById(id).filter(Student.class::isInstance).map(Student.class::cast)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Student profile not found."));
    }

    private void limit(HttpServletRequest request, String action, int threshold) {
        if (!limits.allow(action, request.getRemoteAddr(), threshold)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Try again in one minute.");
        }
    }
}
