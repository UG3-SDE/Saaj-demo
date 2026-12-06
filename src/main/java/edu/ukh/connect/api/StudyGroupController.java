package edu.ukh.connect.api;

import static edu.ukh.connect.service.AdminService.BAGHDAD_ZONE;

import edu.ukh.connect.api.PortalReads.GroupView;
import edu.ukh.connect.api.PortalReads.Page;
import edu.ukh.connect.api.PortalReads.Person;
import edu.ukh.connect.identity.IdentityService.SessionIdentity;
import edu.ukh.connect.model.Group;
import edu.ukh.connect.service.AdminService;
import edu.ukh.connect.service.GroupService;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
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

/** REST endpoints for study group discovery, creation, participation, and organizer controls. */
@RestController
@RequestMapping("/api/study-groups")
public class StudyGroupController {

    public record CreateGroupInput(String title, String topic, String description,
                                   OffsetDateTime meetingAt, String location,
                                   Integer capacity, String clubId) {}

    public record UpdateGroupInput(String title, String topic, String description,
                                   OffsetDateTime meetingAt, String location,
                                   Integer capacity) {}

    private final PortalReads reads;
    private final GroupService groups;
    private final AdminService admins;

    public StudyGroupController(PortalReads reads, GroupService groups, AdminService admins) {
        this.reads = reads;
        this.groups = groups;
        this.admins = admins;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public Page<GroupView> list(
            @AuthenticationPrincipal SessionIdentity principal,
            @RequestParam(defaultValue = "all") String scope,
            @RequestParam(defaultValue = "all") String state,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "") String topic,
            @RequestParam(defaultValue = "") String clubId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return reads.groups(principal.id(), admins.isAdmin(principal.id()),
                scope, state, search, topic, clubId, page, size);
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public GroupView detail(@AuthenticationPrincipal SessionIdentity principal, @PathVariable Long id) {
        return reads.group(principal.id(), id, admins.isAdmin(principal.id()));
    }

    @GetMapping("/{id}/participants")
    @Transactional(readOnly = true)
    public Page<Person> participants(
            @AuthenticationPrincipal SessionIdentity principal,
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {
        boolean admin = admins.isAdmin(principal.id());
        GroupView group = reads.group(principal.id(), id, admin);
        if (!admin && !group.member() && !group.organizer()) {
            throw new SecurityException("Only study group participants, the organizer, or administrators can view the participant list.");
        }
        return reads.participants(id, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GroupView create(
            @AuthenticationPrincipal SessionIdentity principal,
            @RequestBody CreateGroupInput input) {
        if (input.capacity() == null) {
            throw new IllegalArgumentException("Capacity must be between 2 and 100.");
        }
        LocalDateTime meeting = toBaghdadTime(input.meetingAt());
        Long linkedClubId = input.clubId() == null || input.clubId().isBlank()
                ? null
                : PortalReads.parsePositiveId(input.clubId(), "Club ID");
        Group created = groups.createPortalGroup(
                input.title(), input.topic(), input.description(),
                meeting, input.location(), input.capacity(), principal.id(), linkedClubId);
        return reads.group(principal.id(), created.getId(), admins.isAdmin(principal.id()));
    }

    @PutMapping("/{id}")
    public GroupView update(
            @AuthenticationPrincipal SessionIdentity principal,
            @PathVariable Long id,
            @RequestBody UpdateGroupInput input) {
        if (input.capacity() == null) {
            throw new IllegalArgumentException("Capacity must be between 2 and 100.");
        }
        LocalDateTime meeting = toBaghdadTime(input.meetingAt());
        groups.editPortalGroup(id, principal.id(), input.title(), input.topic(),
                input.description(), meeting, input.location(), input.capacity());
        return reads.group(principal.id(), id, admins.isAdmin(principal.id()));
    }

    @PostMapping("/{id}/join")
    public GroupView join(@AuthenticationPrincipal SessionIdentity principal, @PathVariable Long id) {
        groups.joinPortalGroup(id, principal.id());
        return reads.group(principal.id(), id, admins.isAdmin(principal.id()));
    }

    @PostMapping("/{id}/leave")
    public GroupView leave(@AuthenticationPrincipal SessionIdentity principal, @PathVariable Long id) {
        groups.leavePortalGroup(id, principal.id());
        return reads.group(principal.id(), id, admins.isAdmin(principal.id()));
    }

    @PostMapping("/{id}/cancel")
    public GroupView cancel(@AuthenticationPrincipal SessionIdentity principal, @PathVariable Long id) {
        groups.cancelPortalGroup(id, principal.id());
        return reads.group(principal.id(), id, admins.isAdmin(principal.id()));
    }

    @DeleteMapping("/{id}/participants/{studentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeParticipant(
            @AuthenticationPrincipal SessionIdentity principal,
            @PathVariable Long id,
            @PathVariable Long studentId) {
        groups.removePortalParticipant(id, principal.id(), studentId);
    }

    private static LocalDateTime toBaghdadTime(OffsetDateTime timestamp) {
        if (timestamp == null) {
            throw new IllegalArgumentException("Meeting time is required.");
        }
        return timestamp.atZoneSameInstant(BAGHDAD_ZONE).toLocalDateTime();
    }
}
