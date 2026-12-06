package edu.ukh.connect.service;

import edu.ukh.connect.model.Group;
import edu.ukh.connect.DatabaseTest;
import edu.ukh.connect.model.Student;
import edu.ukh.connect.repository.ParticipantRepository;
import edu.ukh.connect.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Protects the transactional PostgreSQL study-group capacity rule. */
class GroupServiceTest extends DatabaseTest {
    @Autowired private GroupService service;
    @Autowired private ClubService clubService;
    @Autowired private MembershipService membershipService;
    @Autowired private ParticipantRepository participants;
    @Autowired private UserRepository users;

    @Autowired private PlatformTransactionManager transactions;

    @Test
    void rolledBackJoinReleasesTheSeatAndOrganizerEditsPersist() {
        Long organizer = createStudent();
        Long student = createStudent();
        LocalDateTime meeting = LocalDateTime.now(AdminService.BAGHDAD_ZONE).plusDays(2);
        Long id = service.createGroup("CSE301", meeting, "Library", 2, organizer, null).getId();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            assertTrue(service.joinGroup(id, student));
            status.setRollbackOnly();
        });
        assertEquals(1, participants.count(id));
        assertTrue(service.joinGroup(id, student));
        assertFalse(service.joinGroup(id, student));
        assertFalse(service.editGroup(id, student, "Changed", meeting, "Room 2", 3));
        assertTrue(service.editGroup(id, organizer, "Changed", meeting, "Room 2", 3));
        assertEquals(3, service.getGroupById(id).orElseThrow().getMaxCapacity());
        assertFalse(service.leaveGroup(id, organizer));
        assertTrue(service.leaveGroup(id, student));
        assertTrue(service.cancelGroup(id, organizer));
        assertFalse(service.joinGroup(id, student));
        assertEquals(1, participants.count(id));
    }

    @Test
    void capacityReductionAndFinalSeatClaimSerialize() throws Exception {
        Long organizer = createStudent();
        Long student = createStudent();
        LocalDateTime meeting = LocalDateTime.now(AdminService.BAGHDAD_ZONE).plusDays(1);
        Long id = service.createGroup("Race", meeting, "Library", 3, organizer, null).getId();
        assertTrue(service.joinGroup(id, createStudent()));
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var join = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return service.joinGroup(id, student);
            });
            var shrink = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                try {
                    return service.editGroup(id, organizer, "Race", meeting, "Library", 2);
                } catch (IllegalArgumentException occupied) {
                    return false;
                }
            });
            boolean joined = join.get(30, TimeUnit.SECONDS);
            assertEquals(!joined, shrink.get(30, TimeUnit.SECONDS));
            assertEquals(joined ? 3 : 2, participants.count(id));
            assertEquals(participants.count(id), service.getGroupById(id).orElseThrow().getMaxCapacity());
        }
    }

    private Long createStudent() {
        return users.saveAndFlush(new Student("Demo", "Science", 2, List.of(), List.of())).getUserId();
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 5})
    void competingStudentsProduceOneSuccessfulJoin(int competitors) throws Exception {
        Group group = service.createGroup("CSE301", LocalDateTime.now(AdminService.BAGHDAD_ZONE)
                .plusDays(1), "Study room", 2, createStudent(), null);
        CyclicBarrier start = new CyclicBarrier(competitors);
        List<Future<Boolean>> joins = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(competitors)) {
            for (int i = 0; i < competitors; i++) {
                long studentId = createStudent();
                joins.add(pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return service.joinGroup(group.getId(), studentId);
                }));
            }
            int successes = 0;
            for (Future<Boolean> join : joins) {
                if (join.get(10, TimeUnit.SECONDS)) {
                    successes++;
                }
            }
            assertEquals(1, successes);
            assertEquals(group.getMaxCapacity(), participants.count(group.getId()));
        }
    }

    @Test
    void rejectsNonexistentStudentsAndFiltersAvailableGroupsInSql() {
        Long organizer = createStudent();
        Long member = createStudent();
        LocalDateTime meeting = LocalDateTime.now(AdminService.BAGHDAD_ZONE).plusDays(3);
        long missingStudent = 999_999_999L;

        assertThrows(IllegalArgumentException.class,
                () -> service.createGroup("Algorithms", meeting, "Lab 1", 2, missingStudent, null));
        assertThrows(IllegalArgumentException.class,
                () -> clubService.joinClub(missingStudent, 1L));
        assertThrows(IllegalArgumentException.class,
                () -> membershipService.joinClub(missingStudent, clubService.getClubById(1L).orElseThrow()));

        Group twoSeatGroup = service.createGroup("Algorithms Midterm", "CSE204", "Graph traversal",
                meeting, "Lab 4", 2, organizer, null);
        assertThrows(IllegalArgumentException.class,
                () -> service.joinGroup(twoSeatGroup.getId(), missingStudent));

        assertEquals(1, service.searchGroups("CSE204", null, true).size());
        assertTrue(service.joinGroup(twoSeatGroup.getId(), member));
        assertTrue(service.searchGroups("CSE204", null, true).isEmpty());
        assertEquals(1, service.searchGroups("CSE204", null, false).size());

        assertTrue(service.removeParticipant(twoSeatGroup.getId(), organizer, member));
        assertEquals(1, service.searchGroups("CSE204", null, true).size());
    }
}
