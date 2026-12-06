package edu.ukh.connect.service;

import edu.ukh.connect.model.Announcement;
import edu.ukh.connect.model.Club;
import edu.ukh.connect.repository.AnnouncementRepository;
import edu.ukh.connect.repository.ClubRepository;
import edu.ukh.connect.repository.ModerationRepository;
import java.util.NoSuchElementException;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Enforces club-scoped leadership and membership authorization for announcements (US-06, US-14).
 */
@Service
@Transactional
public class AnnouncementService {

    private final ClubRepository clubs;
    private final AnnouncementRepository announcements;
    private final ModerationRepository moderation;

    public AnnouncementService(ClubRepository clubs, AnnouncementRepository announcements,
            ModerationRepository moderation) {
        this.clubs = Objects.requireNonNull(clubs);
        this.announcements = Objects.requireNonNull(announcements);
        this.moderation = Objects.requireNonNull(moderation);
    }

    /** Verifies that the caller is an authorized club member or administrator before reading club announcements. */
    public void verifyClubFeedAccess(Long clubId, Long actorId, boolean isAdmin) {
        if (clubId == null || clubId < Club.MIN_ID) {
            throw new IllegalArgumentException("Club ID must be positive.");
        }
        Club club = clubs.findById(clubId)
                .orElseThrow(() -> new NoSuchElementException("Club not found."));
        if (!isAdmin && !club.isMember(actorId)) {
            throw new SecurityException("Join this club to read its announcements.");
        }
    }

    /** Publishes a new announcement authored by an assigned leader of an active club (US-06 AC1, AC3). */
    public Announcement publish(Long clubId, Long actorId, String title, String body) {
        if (clubId == null || clubId < Club.MIN_ID) {
            throw new IllegalArgumentException("Club ID must be positive.");
        }
        Club club = clubs.lockById(clubId)
                .orElseThrow(() -> new NoSuchElementException("Club not found."));
        if (club.isArchived()) {
            throw new IllegalStateException("Cannot publish announcements in an archived club.");
        }
        if (!club.isLeader(actorId)) {
            throw new SecurityException("Only an assigned leader of this club can publish announcements.");
        }
        Announcement created = Announcement.publish(clubId, actorId, title, body);
        return announcements.saveAndFlush(created);
    }

    /** Updates an unmoderated announcement authored in an active club led by the caller (US-06). */
    public Announcement edit(Long announcementId, Long actorId, String newTitle, String newBody) {
        Announcement existing = findUnmoderatedOrThrow(announcementId);
        Club club = clubs.lockById(existing.getClubId())
                .orElseThrow(() -> new NoSuchElementException("Club not found."));
        if (club.isArchived()) {
            throw new IllegalStateException("Cannot edit announcements in an archived club.");
        }
        if (!club.isLeader(actorId)) {
            throw new SecurityException("Only an assigned leader of this club can edit its announcements.");
        }
        existing.updateContent(newTitle, newBody);
        return announcements.saveAndFlush(existing);
    }

    /**
     * Permanently deletes an ordinary unmoderated announcement on behalf of an assigned club leader (US-06 AC2).
     * Moderated announcements are retained in the audit log and cannot be deleted.
     */
    public void delete(Long announcementId, Long actorId) {
        Announcement existing = findUnmoderatedOrThrow(announcementId);
        Club club = clubs.lockById(existing.getClubId())
                .orElseThrow(() -> new NoSuchElementException("Club not found."));
        if (club.isArchived()) {
            throw new IllegalStateException("Cannot delete announcements in an archived club.");
        }
        if (!club.isLeader(actorId)) {
            throw new SecurityException("Only an assigned leader of this club can delete its announcements.");
        }
        announcements.delete(existing);
        announcements.flush();
    }

    private Announcement findUnmoderatedOrThrow(Long announcementId) {
        if (announcementId == null || announcementId < Club.MIN_ID) {
            throw new IllegalArgumentException("Announcement ID must be positive.");
        }
        Announcement existing = announcements.findById(announcementId)
                .orElseThrow(() -> new NoSuchElementException("Announcement not found."));
        if (moderation.isHidden(announcementId)) {
            throw new IllegalStateException("Moderated announcements cannot be modified or deleted.");
        }
        return existing;
    }
}
