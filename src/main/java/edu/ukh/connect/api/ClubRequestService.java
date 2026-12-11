package edu.ukh.connect.api;

import edu.ukh.connect.model.Club;
import edu.ukh.connect.service.AdminService;
import edu.ukh.connect.service.ClubService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.NoSuchElementException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles US-11 student club creation proposals and administrator approval/rejection workflows.
 * Reuses {@link AdminService} and {@link ClubService} so club validation, membership, and leadership
 * rules stay centralized.
 */
@Service
@Transactional
public class ClubRequestService {

    /** Maximum length of a club proposal name. */
    public static final int MAX_NAME_LENGTH = 100;
    /** Maximum length of a club proposal category. */
    public static final int MAX_CATEGORY_LENGTH = 50;
    /** Maximum length of a club proposal short summary. */
    public static final int MAX_SHORT_DESCRIPTION_LENGTH = 160;
    /** Maximum length of a club proposal full description. */
    public static final int MAX_DESCRIPTION_LENGTH = 500;
    /** Maximum length of an administrator review note. */
    public static final int MAX_REVIEW_NOTE_LENGTH = 300;

    private static final ZoneId BAGHDAD_ZONE = ZoneId.of("Asia/Baghdad");

    /** Read projection for a student club creation proposal. */
    public record ClubRequestView(
            String id,
            String requesterId,
            String requesterName,
            String name,
            String category,
            String shortDescription,
            String description,
            String status,
            String reviewNote,
            String createdClubId,
            OffsetDateTime createdAt,
            OffsetDateTime reviewedAt) {
    }

    private final JdbcTemplate sql;
    private final AdminService adminService;
    private final ClubService clubService;

    /** Creates the service backed by database queries and existing club governance services. */
    public ClubRequestService(JdbcTemplate sql, AdminService adminService, ClubService clubService) {
        this.sql = sql;
        this.adminService = adminService;
        this.clubService = clubService;
    }

    /**
     * Submits a new {@code PENDING} club creation request for the authenticated student.
     *
     * @throws IllegalArgumentException if any field violates length or non-blank rules
     * @throws IllegalStateException if an active club or pending proposal already uses the same name
     */
    public ClubRequestView submitRequest(
            Long requesterId,
            String name,
            String category,
            String shortDescription,
            String description) {
        if (requesterId == null || requesterId <= 0) {
            throw new IllegalArgumentException("Authenticated student ID is required.");
        }
        String safeName = requireBounded(name, "Club name", MAX_NAME_LENGTH);
        String safeCategory = requireBounded(category, "Category", MAX_CATEGORY_LENGTH);
        String safeShort = clean(shortDescription);
        if (safeShort.length() > MAX_SHORT_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException(
                    "Short description must be at most " + MAX_SHORT_DESCRIPTION_LENGTH + " characters.");
        }
        String safeDesc = requireBounded(description, "Description", MAX_DESCRIPTION_LENGTH);

        Integer activeClubDup = sql.queryForObject(
                "select count(*) from clubs where archived = false and lower(trim(name)) = lower(?)",
                Integer.class, safeName);
        if (activeClubDup != null && activeClubDup > 0) {
            throw new IllegalStateException("An active club with that name already exists.");
        }

        Integer pendingDup = sql.queryForObject(
                "select count(*) from club_creation_requests where status = 'PENDING' and lower(trim(name)) = lower(?)",
                Integer.class, safeName);
        if (pendingDup != null && pendingDup > 0) {
            throw new IllegalStateException("A pending proposal with that club name already exists.");
        }

        Long id = sql.queryForObject("""
                insert into club_creation_requests (requester_id, name, category, short_description, description)
                values (?, ?, ?, ?, ?)
                returning request_id
                """, Long.class, requesterId, safeName, safeCategory, safeShort, safeDesc);

        return findById(id);
    }

    /** Returns all club creation requests submitted by the authenticated student, newest first. */
    @Transactional(readOnly = true)
    public List<ClubRequestView> listForStudent(Long requesterId) {
        return sql.query("""
                select r.request_id, r.requester_id, a.display_name, r.name, r.category,
                       r.short_description, r.description, r.status, r.review_note,
                       r.created_club_id, r.created_at, r.reviewed_at
                from club_creation_requests r
                join accounts a on a.user_id = r.requester_id
                where r.requester_id = ?
                order by r.created_at desc, r.request_id desc
                """, ClubRequestService::mapRow, requesterId);
    }

    /**
     * Returns all club creation requests for administrators, pending proposals first.
     *
     * @throws SecurityException if {@code adminId} is not an authorized administrator
     */
    @Transactional(readOnly = true)
    public List<ClubRequestView> listForAdmin(Long adminId) {
        adminService.verifyAdmin(adminId);
        return sql.query("""
                select r.request_id, r.requester_id, a.display_name, r.name, r.category,
                       r.short_description, r.description, r.status, r.review_note,
                       r.created_club_id, r.created_at, r.reviewed_at
                from club_creation_requests r
                join accounts a on a.user_id = r.requester_id
                order by case r.status when 'PENDING' then 0 else 1 end,
                         r.created_at desc,
                         r.request_id desc
                """, ClubRequestService::mapRow);
    }

    /**
     * Approves a {@code PENDING} club proposal, creates the club, enrolls the requester as a member,
     * and assigns them as the founding club leader.
     *
     * @throws SecurityException if {@code adminId} is not an administrator
     * @throws NoSuchElementException if {@code requestId} does not exist
     * @throws IllegalStateException if the request is not {@code PENDING}
     */
    public ClubRequestView approve(Long adminId, Long requestId, String reviewNote) {
        adminService.verifyAdmin(adminId);
        ClubRequestView current = findById(requestId);
        if (!"PENDING".equals(current.status())) {
            throw new IllegalStateException("Only pending club requests can be approved.");
        }
        String safeNote = clean(reviewNote);
        if (safeNote.length() > MAX_REVIEW_NOTE_LENGTH) {
            throw new IllegalArgumentException(
                    "Review note must be at most " + MAX_REVIEW_NOTE_LENGTH + " characters.");
        }

        Club created = adminService.createClub(
                adminId,
                current.name(),
                current.category(),
                current.shortDescription(),
                current.description());

        Long requesterId = Long.valueOf(current.requesterId());
        Integer isStudent = sql.queryForObject(
                "select count(*) from students where user_id = ?", Integer.class, requesterId);
        if (isStudent != null && isStudent > 0) {
            clubService.joinClub(created.getClubId(), requesterId);
            adminService.assignClubLeader(adminId, created.getClubId(), requesterId);
        }

        sql.update("""
                update club_creation_requests
                set status = 'APPROVED',
                    reviewed_by = ?,
                    review_note = ?,
                    created_club_id = ?,
                    reviewed_at = now()
                where request_id = ?
                """, adminId, safeNote, created.getClubId(), requestId);

        return findById(requestId);
    }

    /**
     * Rejects a {@code PENDING} club proposal with a required administrator review note.
     *
     * @throws SecurityException if {@code adminId} is not an administrator
     * @throws NoSuchElementException if {@code requestId} does not exist
     * @throws IllegalStateException if the request is not {@code PENDING}
     * @throws IllegalArgumentException if {@code reason} is blank or exceeds limits
     */
    public ClubRequestView reject(Long adminId, Long requestId, String reason) {
        adminService.verifyAdmin(adminId);
        ClubRequestView current = findById(requestId);
        if (!"PENDING".equals(current.status())) {
            throw new IllegalStateException("Only pending club requests can be rejected.");
        }
        String safeReason = requireBounded(reason, "Rejection reason", MAX_REVIEW_NOTE_LENGTH);

        sql.update("""
                update club_creation_requests
                set status = 'REJECTED',
                    reviewed_by = ?,
                    review_note = ?,
                    reviewed_at = now()
                where request_id = ?
                """, adminId, safeReason, requestId);

        return findById(requestId);
    }

    private ClubRequestView findById(Long requestId) {
        if (requestId == null || requestId <= 0) {
            throw new IllegalArgumentException("Request ID must be positive.");
        }
        List<ClubRequestView> rows = sql.query("""
                select r.request_id, r.requester_id, a.display_name, r.name, r.category,
                       r.short_description, r.description, r.status, r.review_note,
                       r.created_club_id, r.created_at, r.reviewed_at
                from club_creation_requests r
                join accounts a on a.user_id = r.requester_id
                where r.request_id = ?
                """, ClubRequestService::mapRow, requestId);
        if (rows.isEmpty()) {
            throw new NoSuchElementException("Club request not found.");
        }
        return rows.getFirst();
    }

    private static ClubRequestView mapRow(ResultSet rs, int idx) throws SQLException {
        OffsetDateTime createdAt = rs.getObject("created_at", OffsetDateTime.class);
        OffsetDateTime reviewedAt = rs.getObject("reviewed_at", OffsetDateTime.class);
        return new ClubRequestView(
                rs.getString("request_id"),
                rs.getString("requester_id"),
                rs.getString("display_name"),
                rs.getString("name"),
                rs.getString("category"),
                rs.getString("short_description"),
                rs.getString("description"),
                rs.getString("status"),
                rs.getString("review_note"),
                rs.getString("created_club_id"),
                createdAt == null ? null : createdAt.atZoneSameInstant(BAGHDAD_ZONE).toOffsetDateTime(),
                reviewedAt == null ? null : reviewedAt.atZoneSameInstant(BAGHDAD_ZONE).toOffsetDateTime());
    }

    private static String requireBounded(String value, String label, int max) {
        String cleaned = clean(value);
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException(label + " is required.");
        }
        if (cleaned.length() > max) {
            throw new IllegalArgumentException(label + " must be at most " + max + " characters.");
        }
        return cleaned;
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
