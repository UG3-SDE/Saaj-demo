package edu.ukh.connect.api;

import edu.ukh.connect.api.PortalReads.ClubView;
import edu.ukh.connect.api.PortalReads.GroupView;
import edu.ukh.connect.api.PortalReads.Notice;
import edu.ukh.connect.identity.IdentityService.SessionIdentity;
import edu.ukh.connect.service.AdminService;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoint aggregating the personalized student dashboard (US-12). */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    public record DashboardView(List<ClubView> joinedClubs,
                                List<GroupView> upcomingGroups,
                                List<Notice> recentAnnouncements) {}

    private final PortalReads reads;
    private final AdminService admins;

    public DashboardController(PortalReads reads, AdminService admins) {
        this.reads = reads;
        this.admins = admins;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public DashboardView overview(
            @AuthenticationPrincipal SessionIdentity principal,
            @RequestParam(defaultValue = "4") int announcementLimit) {
        if (announcementLimit < 1 || announcementLimit > 20) {
            throw new IllegalArgumentException("Announcement limit must be between 1 and 20.");
        }
        boolean admin = admins.isAdmin(principal.id());
        List<ClubView> joinedClubs = reads.clubs(principal.id(), admin, "joined", "", "", 0, 50).items();
        List<GroupView> upcomingGroups = reads.groups(principal.id(), admin, "mine", "upcoming", "", "", "", 0, 50).items();
        List<Notice> announcements = reads.joinedClubAnnouncements(principal.id(), 0, announcementLimit).items();
        return new DashboardView(joinedClubs, upcomingGroups, announcements);
    }
}
