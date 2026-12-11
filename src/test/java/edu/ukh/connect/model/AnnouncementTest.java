package edu.ukh.connect.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Black-box unit tests for US-06, publishing and managing club announcements. */
class AnnouncementTest {

    @Test
    void constructorAcceptsSmallestClubIdAndSingleCharacterContent() {
        // Setup
        Long clubId = 1L;

        // Call
        Announcement announcement = new Announcement(clubId, "A", "B");

        // Assertion
        assertEquals(clubId, announcement.getClubId());
        assertEquals("A", announcement.getTitle());
        assertEquals("B", announcement.getBody());
    }

    @Test
    void updateChangesTitleAndBodyAndPreservesClubIdAndCreationTime() {
        // Setup
        Long clubId = 7L;
        Announcement announcement = new Announcement(clubId, "Practice", "Meet on Friday.");
        LocalDateTime createdAt = announcement.getCreatedAt();

        // Call
        announcement.updateContent("New practice time", "Meet on Saturday.");

        // Assertion
        assertEquals("New practice time", announcement.getTitle());
        assertEquals("Meet on Saturday.", announcement.getBody());
        assertEquals(clubId, announcement.getClubId());
        assertEquals(createdAt, announcement.getCreatedAt());
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L, -10L})
    void constructorRejectsNonPositiveClubId(Long clubId) {
        // Setup
        String title = "Practice";
        String body = "Meet on Friday.";

        // Call and Assertion
        assertThrows(IllegalArgumentException.class, () -> new Announcement(clubId, title, body));
    }

    @Test
    void updateWithEmptyBodyThrowsAndPreservesOriginalContent() {
        // Setup
        String originalTitle = "Practice";
        String originalBody = "Meet on Friday.";
        Announcement announcement = new Announcement(7L, originalTitle, originalBody);

        // Call and assert the expected exception
        assertThrows(IllegalArgumentException.class, () -> announcement.updateContent("New practice time", ""));

        // Assertion
        assertEquals(originalTitle, announcement.getTitle());
        assertEquals(originalBody, announcement.getBody());
    }
}
