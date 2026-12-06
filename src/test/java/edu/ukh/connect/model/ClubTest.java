package edu.ukh.connect.model;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests club membership, JPA entity equality, and identifier immutability rules. */
class ClubTest {
    private static final long CLUB_ID = 1L;
    private static final long STUDENT_ID = 2L;
    private static final int EXPECTED_MEMBER_COUNT = 1;

    @Test
    void add_member_does_not_count_duplicate_memberships() {
        Club club = new Club(CLUB_ID, "Robotics Club", "Technology", "Campus robotics projects");

        assertTrue(club.addMember(STUDENT_ID));
        assertFalse(club.addMember(STUDENT_ID));
        assertTrue(club.isMember(STUDENT_ID));
        assertEquals(EXPECTED_MEMBER_COUNT, club.getMemberCount());
    }

    @Test
    void transientClubsAreDistinctAndHashCodeRemainsStable() {
        Club firstTransient = new Club("Movie Society", "Movie", "Short summary", "Weekly screenings");
        Club secondTransient = new Club("Sports Society", "Sports", "Fitness", "Campus football");
        Club persistedSameIdA = new Club(CLUB_ID, "Movie Society", "Movie", "Weekly screenings");
        Club persistedSameIdB = new Club(CLUB_ID, "Renamed Movie Society", "Movie", "Updated screenings");
        Club persistedDifferentId = new Club(2L, "Sports Society", "Sports", "Campus football");

        assertEquals(firstTransient, firstTransient);
        assertNotEquals(firstTransient, secondTransient);
        assertNotEquals(firstTransient, persistedSameIdA);
        assertEquals(persistedSameIdA, persistedSameIdB);
        assertNotEquals(persistedSameIdA, persistedDifferentId);
        assertEquals(firstTransient.hashCode(), persistedSameIdA.hashCode());

        Set<Club> set = new HashSet<>();
        set.add(firstTransient);
        set.add(secondTransient);
        assertEquals(2, set.size());
    }

    @Test
    void generatedEntityIdentifiersHaveNoPublicSetters() {
        for (Class<?> entityType : new Class<?>[]{
                Group.class, Club.class, User.class, Student.class, Announcement.class, ClubMembership.class
        }) {
            boolean hasPublicIdSetter = Arrays.stream(entityType.getMethods())
                    .map(Method::getName)
                    .anyMatch(name -> name.equals("setId")
                            || name.equals("setClubId")
                            || name.equals("setUserId")
                            || name.equals("setAnnouncementId")
                            || name.equals("setMembershipId"));
            assertFalse(hasPublicIdSetter,
                    () -> entityType.getSimpleName() + " should not expose a public identifier setter");
        }
    }
}
