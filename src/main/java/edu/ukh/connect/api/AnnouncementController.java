package edu.ukh.connect.api;

import edu.ukh.connect.api.ClubController.AnnouncementInput;
import edu.ukh.connect.api.PortalReads.Notice;
import edu.ukh.connect.api.PortalReads.Page;
import edu.ukh.connect.identity.IdentityService.SessionIdentity;
import edu.ukh.connect.service.AnnouncementService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for reading joined-club announcements and leader edits/deletions (US-06, US-12). */
@RestController
@RequestMapping("/api/announcements")
public class AnnouncementController {

    private final PortalReads reads;
    private final AnnouncementService announcements;

    public AnnouncementController(PortalReads reads, AnnouncementService announcements) {
        this.reads = reads;
        this.announcements = announcements;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public Page<Notice> listJoined(
            @AuthenticationPrincipal SessionIdentity principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return reads.joinedClubAnnouncements(principal.id(), page, size);
    }

    @PutMapping("/{id}")
    public Notice edit(
            @AuthenticationPrincipal SessionIdentity principal,
            @PathVariable Long id,
            @RequestBody AnnouncementInput input) {
        announcements.edit(id, principal.id(), input.title(), input.body());
        return reads.notice(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal SessionIdentity principal, @PathVariable Long id) {
        announcements.delete(id, principal.id());
    }
}
