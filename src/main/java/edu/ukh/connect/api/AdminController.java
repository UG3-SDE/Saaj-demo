package edu.ukh.connect.api;

import static edu.ukh.connect.service.AdminService.BAGHDAD_ZONE;

import edu.ukh.connect.api.PortalReads.ClubView;
import edu.ukh.connect.api.PortalReads.Counts;
import edu.ukh.connect.api.PortalReads.GroupView;
import edu.ukh.connect.api.PortalReads.ModerationEntryView;
import edu.ukh.connect.api.PortalReads.Notice;
import edu.ukh.connect.api.PortalReads.Page;
import edu.ukh.connect.api.PortalReads.Person;
import edu.ukh.connect.identity.IdentityService.SessionIdentity;
import edu.ukh.connect.model.Club;
import edu.ukh.connect.service.AdminService;
import java.util.List;
import java.util.NoSuchElementException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for administrator governance and direct content moderation (US-13, US-14). */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    public record ClubInput(String name, String category, String shortDescription, String description) {}
    public record LeaderInput(String studentId) {}
    public record ModerationInput(String reason) {}
    public record ModerationStatus(String action, String targetId) {}

    private final PortalReads reads;
    private final AdminService admins;

    public AdminController(PortalReads reads, AdminService admins) {
        this.reads = reads;
        this.admins = admins;
    }

    @GetMapping("/counts")
    @Transactional(readOnly = true)
    public Counts counts(@AuthenticationPrincipal SessionIdentity principal) {
        admins.verifyAdmin(principal.id());
        return reads.counts();
    }

    @GetMapping("/students")
    @Transactional(readOnly = true)
    public Page<Person> students(
            @AuthenticationPrincipal SessionIdentity principal,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {
        admins.verifyAdmin(principal.id());
        return reads.students(search, page, size);
    }

    @GetMapping("/clubs")
    @Transactional(readOnly = true)
    public Page<ClubView> clubs(
            @AuthenticationPrincipal SessionIdentity principal,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "") String category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {
        admins.verifyAdmin(principal.id());
        return reads.clubs(principal.id(), true, "all", search, category, page, size);
    }

    @PostMapping("/clubs")
    @ResponseStatus(HttpStatus.CREATED)
    public ClubView createClub(
            @AuthenticationPrincipal SessionIdentity principal,
            @RequestBody ClubInput input) {
        Club created = admins.createClub(principal.id(), input.name(), input.category(),
                input.shortDescription(), input.description());
        return reads.club(principal.id(), created.getClubId(), true);
    }

    @PutMapping("/clubs/{id}")
    public ClubView editClub(
            @AuthenticationPrincipal SessionIdentity principal,
            @PathVariable Long id,
            @RequestBody ClubInput input) {
        admins.editClub(principal.id(), id, input.name(), input.category(),
                input.shortDescription(), input.description());
        return reads.club(principal.id(), id, true);
    }

    @PostMapping("/clubs/{id}/archive")
    public ClubView archiveClub(@AuthenticationPrincipal SessionIdentity principal, @PathVariable Long id) {
        if (!admins.archiveClub(principal.id(), id)) {
            throw new IllegalStateException("Club is already archived.");
        }
        return reads.club(principal.id(), id, true);
    }

    @PostMapping("/clubs/{id}/restore")
    public ClubView restoreClub(@AuthenticationPrincipal SessionIdentity principal, @PathVariable Long id) {
        if (!admins.restoreClub(principal.id(), id)) {
            throw new IllegalStateException("Club is already active.");
        }
        return reads.club(principal.id(), id, true);
    }

    @PostMapping("/clubs/{id}/leaders")
    public List<Person> assignLeader(
            @AuthenticationPrincipal SessionIdentity principal,
            @PathVariable Long id,
            @RequestBody LeaderInput input) {
        Long studentId = PortalReads.parsePositiveId(input.studentId(), "Student ID");
        admins.assignClubLeader(principal.id(), id, studentId);
        return reads.leaders(id);
    }

    @DeleteMapping("/clubs/{id}/leaders/{studentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeLeader(
            @AuthenticationPrincipal SessionIdentity principal,
            @PathVariable Long id,
            @PathVariable Long studentId) {
        if (!admins.removeClubLeader(principal.id(), id, studentId)) {
            throw new NoSuchElementException("Student is not an assigned leader of this club.");
        }
    }

    @GetMapping("/announcements")
    @Transactional(readOnly = true)
    public Page<Notice> announcements(
            @AuthenticationPrincipal SessionIdentity principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        admins.verifyAdmin(principal.id());
        return reads.allVisibleAnnouncements(page, size);
    }

    @PostMapping("/announcements/{id}/hide")
    public ModerationStatus hideAnnouncement(
            @AuthenticationPrincipal SessionIdentity principal,
            @PathVariable Long id,
            @RequestBody ModerationInput input) {
        if (!admins.hideAnnouncement(principal.id(), id, input.reason())) {
            throw new IllegalStateException("Announcement has already been hidden.");
        }
        return new ModerationStatus(AdminService.ModerationAction.HIDE_ANNOUNCEMENT.name(), id.toString());
    }

    @GetMapping("/study-groups")
    @Transactional(readOnly = true)
    public Page<GroupView> studyGroups(
            @AuthenticationPrincipal SessionIdentity principal,
            @RequestParam(defaultValue = "all") String state,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        admins.verifyAdmin(principal.id());
        return reads.groups(principal.id(), true, "all", state, search, "", "", page, size);
    }

    @PostMapping("/study-groups/{id}/cancel")
    public GroupView cancelStudyGroup(
            @AuthenticationPrincipal SessionIdentity principal,
            @PathVariable Long id,
            @RequestBody ModerationInput input) {
        if (!admins.cancelStudyGroup(principal.id(), id, input.reason())) {
            throw new IllegalStateException("Study group is already cancelled.");
        }
        return reads.group(principal.id(), id, true);
    }

    @PostMapping("/study-groups/{id}/archive")
    public GroupView archiveStudyGroup(
            @AuthenticationPrincipal SessionIdentity principal,
            @PathVariable Long id,
            @RequestBody ModerationInput input) {
        if (!admins.archiveStudyGroup(principal.id(), id, input.reason())) {
            throw new IllegalStateException("Study group is already archived.");
        }
        return reads.group(principal.id(), id, true);
    }

    @GetMapping("/moderation")
    @Transactional(readOnly = true)
    public List<ModerationEntryView> moderationLog(@AuthenticationPrincipal SessionIdentity principal) {
        return admins.getModerationLog(principal.id()).stream()
                .map(entry -> new ModerationEntryView(
                        entry.getAction().name(),
                        entry.getTargetId().toString(),
                        entry.getAdminId().toString(),
                        entry.getReason(),
                        entry.getTimestamp().atZone(BAGHDAD_ZONE).toOffsetDateTime()))
                .toList();
    }
}
