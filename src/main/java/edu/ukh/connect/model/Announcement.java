package edu.ukh.connect.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Represents an announcement published by a university club.
 * Related requirement: US-06.
 */
@Entity
@Table(name = "announcements")
public class Announcement {

    private static final ZoneId BAGHDAD = ZoneId.of("Asia/Baghdad");
    public static final int MAX_TITLE_LENGTH = 120;
    public static final int MAX_BODY_LENGTH = 5000;

    protected Announcement() {
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long announcementId;
    private Long clubId;
    @Column(name = "author_id")
    private Long authorId;
    private String title;
    private String body;
    private LocalDateTime createdAt;
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Creates a new club announcement with a specified identifier.
     */
    public Announcement(Long announcementId, Long clubId,
            String title, String body) {

        this(clubId, title, body);
        if (announcementId == null || announcementId <= 0) {
            throw new IllegalArgumentException("IDs must be positive.");
        }

        this.announcementId = announcementId;
    }

    /** Creates an announcement with a database-generated ID. */
    public Announcement(Long clubId, String title, String body) {
        if (clubId == null || clubId <= 0) {
            throw new IllegalArgumentException("Club ID must be positive.");
        }
        validateContent(title, body);
        this.clubId = clubId;
        this.title = title.trim();
        this.body = body.trim();
        this.createdAt = LocalDateTime.now(BAGHDAD);
        this.updatedAt = this.createdAt;
    }

    /** Creates an authored announcement published by an assigned club leader. */
    public static Announcement publish(Long clubId, Long authorId, String title, String body) {
        if (authorId == null || authorId <= 0) {
            throw new IllegalArgumentException("Author ID must be positive.");
        }
        Announcement announcement = new Announcement(clubId, title, body);
        announcement.authorId = authorId;
        return announcement;
    }

    public Long getAnnouncementId() {
        return announcementId;
    }

    public Long getClubId() {
        return clubId;
    }

    public Long getAuthorId() {
        return authorId;
    }

    public String getTitle() {
        return title;
    }

    public String getBody() {
        return body;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt == null ? createdAt : updatedAt;
    }

    /**
     * Updates the title and body of an announcement.
     */
    public void updateContent(String newTitle, String newBody) {
        validateContent(newTitle, newBody);
        this.title = newTitle.trim();
        this.body = newBody.trim();
        this.updatedAt = LocalDateTime.now(BAGHDAD);
    }

    private void validateContent(String title, String body) {
        if (title == null || title.isBlank() || title.trim().length() > MAX_TITLE_LENGTH
                || body == null || body.isBlank() || body.trim().length() > MAX_BODY_LENGTH) {
            throw new IllegalArgumentException(
                    "Title (1-120 chars) and body (1-5000 chars) are required.");
        }
    }
}
