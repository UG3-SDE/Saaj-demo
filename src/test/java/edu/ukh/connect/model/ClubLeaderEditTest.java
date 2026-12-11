package edu.ukh.connect.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Tests an assigned leader's edit of club details for US-05. */
class ClubLeaderEditTest {

    @Test
    void leaderCanSaveDescriptionAtMaximumLength() {
        // Setup
        Club club = new Club("Engineering", "Technology", "Weekly meetings");
        Long leaderId = 2L;
        club.assignLeader(leaderId);
        String description = "D".repeat(500);

        // Call
        club.updateDetails(leaderId, "Engineering", description);

        // Assertion
        assertEquals(description, club.getDescription());
    }
}
