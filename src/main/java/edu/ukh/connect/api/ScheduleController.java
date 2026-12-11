package edu.ukh.connect.api;

import edu.ukh.connect.api.PortalReads.Page;
import edu.ukh.connect.api.ScheduleReads.LectureSessionView;
import edu.ukh.connect.api.ScheduleReads.ScheduleMeta;
import edu.ukh.connect.identity.IdentityService.SessionIdentity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for browsing and filtering UKH lecture timetables. */
@RestController
@RequestMapping("/api/schedules")
public class ScheduleController {

    private final ScheduleReads reads;

    public ScheduleController(ScheduleReads reads) {
        this.reads = reads;
    }

    @GetMapping("/meta")
    @Transactional(readOnly = true)
    public ScheduleMeta meta() {
        return reads.meta();
    }

    @GetMapping
    @Transactional(readOnly = true)
    public Page<LectureSessionView> list(
            @AuthenticationPrincipal SessionIdentity principal,
            @RequestParam(defaultValue = "false") boolean mine,
            @RequestParam(defaultValue = "") String department,
            @RequestParam(defaultValue = "") String level,
            @RequestParam(defaultValue = "") String major,
            @RequestParam(defaultValue = "") String day,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "200") int size) {
        return reads.sessions(principal.id(), mine, department, level, major, day, search, page, size);
    }
}
