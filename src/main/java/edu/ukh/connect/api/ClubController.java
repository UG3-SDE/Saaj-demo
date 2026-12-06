package edu.ukh.connect.api;

import edu.ukh.connect.api.PortalReads.ClubView;
import edu.ukh.connect.api.PortalReads.Notice;
import edu.ukh.connect.api.PortalReads.Page;
import edu.ukh.connect.api.PortalReads.Person;
import edu.ukh.connect.identity.IdentityService.SessionIdentity;
import edu.ukh.connect.model.Announcement;
import edu.ukh.connect.repository.ClubRepository;
import edu.ukh.connect.service.AdminService;
import edu.ukh.connect.service.AnnouncementService;
import edu.ukh.connect.service.ClubService;
import java.util.List;
import java.util.NoSuchElementException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for club discovery, membership workflows, leader edits, and club announcements. */
@RestController
@RequestMapping("/api/clubs")
public class ClubController {

    public record MembershipView(String clubId, boolean member, int memberCount) {}
    public record DescriptionInput(String shortDescription, String description) {}
    public record AnnouncementInput(String title, String body) {}

    private final PortalReads reads;
    private final ClubService clubs;
    private final AnnouncementService announcements;
    private final AdminService admins;

    public ClubController(PortalReads reads, ClubService clubs,
            AnnouncementService announcements, AdminService admins) {
        this.reads = reads;
        this.clubs = clubs;
        this.announcements = announcements;
        this.admins = admins;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public Page<ClubView> list(
            @AuthenticationPrincipal SessionIdentity principal,
            @RequestParam(defaultValue = "active") String scope,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "") String category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return reads.clubs(principal.id(), admins.isAdmin(principal.id()), scope, search, category, page, size);
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public ClubView detail(@AuthenticationPrincipal SessionIdentity principal, @PathVariable Long id) {
        return reads.club(principal.id(), id, admins.isAdmin(principal.id()));
    }

    @GetMapping("/{id}/leaders")
    @Transactional(readOnly = true)
    public List<Person> leaders(@AuthenticationPrincipal SessionIdentity principal, @PathVariable Long id) {
        reads.club(principal.id(), id, admins.isAdmin(principal.id()));
        return reads.leaders(id);
    }

    @PostMapping("/{id}/join")
    public MembershipView join(@AuthenticationPrincipal SessionIdentity principal, @PathVariable Long id) {
        ClubService.JoinClubResult result = clubs.joinClub(principal.id(), id);
        if (result.isSuccess()) {
            return new MembershipView(id.toString(), true, result.getMemberCount());
        }
        if (result.getStatus() == ClubRepository.JoinStatus.NOT_FOUND) {
            throw new NoSuchElementException(result.getMessage());
        }
        throw new IllegalStateException(result.getMessage());
    }

    @PostMapping("/{id}/leave")
    public MembershipView leave(@AuthenticationPrincipal SessionIdentity principal, @PathVariable Long id) {
        ClubService.LeaveClubResult result = clubs.leaveClub(principal.id(), id);
        if (result.isSuccess()) {
            return new MembershipView(id.toString(), false, result.getMemberCount());
        }
        if (result.getStatus() == ClubService.LeaveStatus.NOT_FOUND) {
            throw new NoSuchElementException(result.getMessage());
        }
        throw new IllegalStateException(result.getMessage());
    }

    @PutMapping("/{id}/description")
    public ClubView updateDescription(
            @AuthenticationPrincipal SessionIdentity principal,
            @PathVariable Long id,
            @RequestBody DescriptionInput input) {
        clubs.updateClubDescriptions(id, principal.id(), input.shortDescription(), input.description());
        return reads.club(principal.id(), id, admins.isAdmin(principal.id()));
    }

    @GetMapping("/{id}/announcements")
    @Transactional(readOnly = true)
    public Page<Notice> clubAnnouncements(
            @AuthenticationPrincipal SessionIdentity principal,
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        announcements.verifyClubFeedAccess(id, principal.id(), admins.isAdmin(principal.id()));
        return reads.clubAnnouncements(id, page, size);
    }

    @PostMapping("/{id}/announcements")
    @ResponseStatus(HttpStatus.CREATED)
    public Notice publishAnnouncement(
            @AuthenticationPrincipal SessionIdentity principal,
            @PathVariable Long id,
            @RequestBody AnnouncementInput input) {
        Announcement created = announcements.publish(id, principal.id(), input.title(), input.body());
        return reads.notice(created.getAnnouncementId());
    }
}
