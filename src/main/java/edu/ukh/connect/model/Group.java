package edu.ukh.connect.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.ZoneId;

@Entity(name = "StudyGroup")
@Table(name = "study_groups")
public class Group {

    protected Group() {
    }

    private static final ZoneId BAGHDAD = ZoneId.of("Asia/Baghdad");

    public static final int MIN_CAPACITY = 2;
    public static final int MAX_CAPACITY = 100;
    public static final int MAX_TITLE_LENGTH = 120;
    public static final int MAX_TOPIC_LENGTH = 80;
    public static final int MAX_VENUE_LENGTH = 120;
    public static final int MAX_DESCRIPTION_LENGTH = 2000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(length = MAX_TITLE_LENGTH)
    private String title;
    private String courseTopic;
    @Column(length = MAX_DESCRIPTION_LENGTH, nullable = false)
    private String description = "";
    private LocalDateTime meetingDateTime;
    private String venue;
    private int maxCapacity;
    private Long organizerId;
    private Long clubId;
    @Enumerated(EnumType.STRING)
    private GroupStatus status;

    /**
     * Creates a new active study group using course topic as default title.
     */
    public Group(
            String courseTopic,
            LocalDateTime meetingDateTime,
            String venue,
            int maxCapacity,
            Long organizerId,
            Long clubId) {
        this(courseTopic, courseTopic, "", meetingDateTime, venue, maxCapacity, organizerId, clubId);
    }

    /**
     * Creates a new active study group with explicit title and description.
     */
    public Group(
            String title,
            String courseTopic,
            String description,
            LocalDateTime meetingDateTime,
            String venue,
            int maxCapacity,
            Long organizerId,
            Long clubId) {

        String checkedTitle = validateTitle(title);
        String checkedDescription = validateDescription(description);
        validateDetails(courseTopic, meetingDateTime, venue, maxCapacity);

        if (organizerId == null || organizerId <= 0) {
            throw new IllegalArgumentException("Organizer ID must be positive.");
        }

        if (clubId != null && clubId <= 0) {
            throw new IllegalArgumentException("Club ID must be positive.");
        }

        this.title = checkedTitle;
        this.courseTopic = courseTopic.trim();
        this.description = checkedDescription;
        this.meetingDateTime = meetingDateTime;
        this.venue = venue.trim();
        this.maxCapacity = maxCapacity;
        this.organizerId = organizerId;
        this.clubId = clubId;
        this.status = GroupStatus.OPEN;
    }

    public enum GroupStatus {
        OPEN,
        FULL,
        CANCELLED,
        PAST,
        ARCHIVED
    }

    public Long getId() {
        return id;
    }

    public String getTitle() {
        return title == null || title.isBlank() ? courseTopic : title;
    }

    public String getCourseTopic() {
        return courseTopic;
    }

    public String getDescription() {
        return description == null ? "" : description;
    }

    public LocalDateTime getMeetingDateTime() {
        return meetingDateTime;
    }

    public String getVenue() {
        return venue;
    }

    public int getMaxCapacity() {
        return maxCapacity;
    }

    public Long getOrganizerId() {
        return organizerId;
    }

    public Long getClubId() {
        return clubId;
    }

    /**
     * Determines the current study group status.
     */
    public GroupStatus getStatus(
            int currentParticipants,
            LocalDateTime currentTime) {

        if (currentParticipants < 0 || currentTime == null) {
            throw new IllegalArgumentException("Invalid participant count or time.");
        }

        if (status == GroupStatus.ARCHIVED || status == GroupStatus.CANCELLED) {
            return status;
        }

        if (!meetingDateTime.isAfter(currentTime)) {
            return GroupStatus.PAST;
        }

        if (currentParticipants >= maxCapacity) {
            return GroupStatus.FULL;
        }

        return GroupStatus.OPEN;
    }

    /** Checks whether the group can accept another participant. */
    public boolean hasAvailableSeat(int currentParticipants) {
        return currentParticipants >= 0 && currentParticipants < maxCapacity;
    }

    /**
     * Checks whether another participant can join.
     * Does not reserve the seat.
     */
    public boolean isJoinable(
            int currentParticipants,
            LocalDateTime currentTime) {

        return isActive(currentTime) && hasAvailableSeat(currentParticipants);
    }

    /**
     * Updates group details without exceeding capacity.
     */
    public void updateDetails(
            String courseTopic,
            LocalDateTime meetingDateTime,
            String venue,
            int maxCapacity,
            int currentParticipants) {
        updateDetails(courseTopic, courseTopic, this.description, meetingDateTime,
                venue, maxCapacity, currentParticipants);
    }

    /**
     * Updates full study group details including title and description without exceeding capacity.
     */
    public void updateDetails(
            String title,
            String courseTopic,
            String description,
            LocalDateTime meetingDateTime,
            String venue,
            int maxCapacity,
            int currentParticipants) {

        if (!isActive(LocalDateTime.now(BAGHDAD))) {
            throw new IllegalStateException("Only active groups can be edited.");
        }

        String checkedTitle = validateTitle(title);
        String checkedDescription = validateDescription(description);
        validateDetails(courseTopic, meetingDateTime, venue, maxCapacity);

        if (currentParticipants < 0 || maxCapacity < currentParticipants) {
            throw new IllegalArgumentException("Capacity cannot be below the participant count.");
        }

        this.title = checkedTitle;
        this.courseTopic = courseTopic.trim();
        this.description = checkedDescription;
        this.meetingDateTime = meetingDateTime;
        this.venue = venue.trim();
        this.maxCapacity = maxCapacity;
    }

    /**
     * Cancels an active study group.
     */
    public void cancel() {
        if (!isActive(LocalDateTime.now(BAGHDAD))) {
            throw new IllegalStateException("Only active groups can be cancelled.");
        }

        this.status = GroupStatus.CANCELLED;
    }

    /**
     * Archives the study group.
     * Administrator authorization is checked by the service.
     */
    public void archive() {
        this.status = GroupStatus.ARCHIVED;
    }

    /**
     * Checks whether the group is still active.
     */
    public boolean isActive(LocalDateTime currentTime) {
        return currentTime != null
                && status == GroupStatus.OPEN
                && meetingDateTime.isAfter(currentTime);
    }

    private String validateTitle(String candidate) {
        if (candidate == null || candidate.isBlank() || candidate.trim().length() > MAX_TITLE_LENGTH) {
            throw new IllegalArgumentException("Group title must contain 1 to 120 characters.");
        }
        return candidate.trim();
    }

    private String validateDescription(String candidate) {
        if (candidate == null) {
            return "";
        }
        String trimmed = candidate.trim();
        if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException("Group description may contain at most 2000 characters.");
        }
        return trimmed;
    }

    private void validateDetails(
            String courseTopic,
            LocalDateTime meetingDateTime,
            String venue,
            int maxCapacity) {

        if (courseTopic == null || courseTopic.isBlank() || courseTopic.trim().length() > MAX_TOPIC_LENGTH) {
            throw new IllegalArgumentException("Course topic must contain 1 to 80 characters.");
        }

        if (meetingDateTime == null || !meetingDateTime.isAfter(LocalDateTime.now(BAGHDAD))) {
            throw new IllegalArgumentException("Meeting time must be in the future.");
        }

        if (venue == null || venue.isBlank() || venue.trim().length() > MAX_VENUE_LENGTH) {
            throw new IllegalArgumentException("Venue must contain 1 to 120 characters.");
        }

        if (maxCapacity < MIN_CAPACITY || maxCapacity > MAX_CAPACITY) {
            throw new IllegalArgumentException("Capacity must be between 2 and 100.");
        }
    }
}
