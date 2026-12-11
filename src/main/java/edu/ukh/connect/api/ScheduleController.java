package edu.ukh.connect.api;

import edu.ukh.connect.api.PortalReads.Page;
import edu.ukh.connect.api.SchedulePreferenceService.TimetablePreferenceView;
import edu.ukh.connect.api.ScheduleReads.FreeRoomsResponse;
import edu.ukh.connect.api.ScheduleReads.LectureSessionView;
import edu.ukh.connect.api.ScheduleReads.ScheduleMeta;
import edu.ukh.connect.identity.IdentityService.SessionIdentity;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for browsing university-wide UKH lecture timetables and managing
 * account-scoped personal timetable preferences.
 */
@RestController
@RequestMapping("/api/schedules")
public class ScheduleController {

    /** Request body for updating a student's saved primary cohort and pinned sessions. */
    public record SavePreferencesRequest(
            String department,
            String level,
            String major,
            List<Long> pinnedSessionIds) {
    }

    private final ScheduleReads reads;
    private final SchedulePreferenceService preferences;

    /** Creates the timetable controller backed by schedule reads and preference persistence. */
    public ScheduleController(ScheduleReads reads, SchedulePreferenceService preferences) {
        this.reads = reads;
        this.preferences = preferences;
    }

    /** Returns university-wide timetable hierarchy and active academic term metadata. */
    @GetMapping("/meta")
    @Transactional(readOnly = true)
    public ScheduleMeta meta() {
        return reads.meta();
    }

    /** Returns a bounded page of lecture sessions for unrestricted browsing or personal courses. */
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

    /** Returns university-wide classroom availability for a given UKH day and time. */
    @GetMapping("/rooms/free")
    @Transactional(readOnly = true)
    public FreeRoomsResponse freeRooms(
            @RequestParam(defaultValue = "") String day,
            @RequestParam(defaultValue = "") String time) {
        return reads.freeRooms(day, time);
    }

    /** Returns the authenticated student's saved primary timetable cohort and pinned sessions. */
    @GetMapping("/preferences")
    public TimetablePreferenceView getPreferences(@AuthenticationPrincipal SessionIdentity principal) {
        return preferences.getPreferences(principal.id());
    }

    /** Saves or updates the authenticated student's primary timetable cohort and pinned sessions. */
    @PutMapping("/preferences")
    public TimetablePreferenceView savePreferences(
            @AuthenticationPrincipal SessionIdentity principal,
            @RequestBody SavePreferencesRequest request) {
        return preferences.savePreferences(
                principal.id(),
                request.department(),
                request.level(),
                request.major(),
                request.pinnedSessionIds());
    }

    /** Clears the authenticated student's saved timetable cohort and pinned sessions. */
    @DeleteMapping("/preferences")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearPreferences(@AuthenticationPrincipal SessionIdentity principal) {
        preferences.clearPreferences(principal.id());
    }
}
