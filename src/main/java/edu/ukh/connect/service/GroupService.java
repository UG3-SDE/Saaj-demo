package edu.ukh.connect.service;

import edu.ukh.connect.model.Club;
import edu.ukh.connect.model.Group;
import edu.ukh.connect.repository.ClubRepository;
import edu.ukh.connect.repository.GroupRepository;
import edu.ukh.connect.repository.ParticipantRepository;
import edu.ukh.connect.repository.UserRepository;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Persists study groups and serializes seat and lifecycle changes on the group row. */
@Service
@Transactional
public class GroupService {
    private static final ZoneId BAGHDAD = ZoneId.of("Asia/Baghdad");
    private static final int MIN_CAPACITY = Group.MIN_CAPACITY;
    private static final int MAX_CAPACITY = Group.MAX_CAPACITY;

    private final ClubRepository clubs;
    private final GroupRepository groups;
    private final ParticipantRepository participants;
    private final UserRepository users;

    public GroupService(ClubRepository clubs, GroupRepository groups,
            ParticipantRepository participants, UserRepository users) {
        this.clubs = Objects.requireNonNull(clubs);
        this.groups = Objects.requireNonNull(groups);
        this.participants = Objects.requireNonNull(participants);
        this.users = Objects.requireNonNull(users);
    }

    public Group createGroup(String courseTopic, LocalDateTime meetingDateTime,
            String venue, int maxCapacity, Long organizerId, Long clubId) {
        return createGroup(courseTopic, courseTopic, "", meetingDateTime,
                venue, maxCapacity, organizerId, clubId);
    }

    public Group createGroup(String title, String courseTopic, String description,
            LocalDateTime meetingDateTime, String venue, int maxCapacity,
            Long organizerId, Long clubId) {
        if (organizerId == null || organizerId <= 0 || !users.existsStudentById(organizerId)
                || !eligible(organizerId, clubId)) {
            throw new IllegalArgumentException("Invalid organizer or club membership.");
        }
        validateDetails(courseTopic, meetingDateTime, venue, maxCapacity);
        Group group = new Group(title, courseTopic, description, meetingDateTime,
                venue, maxCapacity, organizerId, clubId);
        groups.saveAndFlush(group);
        participants.add(group.getId(), organizerId);
        return group;
    }

    /** Creates a study group with explicit HTTP-grade authorization and lifecycle checks. */
    public Group createPortalGroup(String title, String courseTopic, String description,
            LocalDateTime meetingDateTime, String venue, int maxCapacity,
            Long organizerId, Long clubId) {
        requireExistingStudent(organizerId);
        if (clubId != null) {
            if (clubId <= 0) {
                throw new IllegalArgumentException("Club ID must be positive.");
            }
            Club club = clubs.lockById(clubId)
                    .orElseThrow(() -> new NoSuchElementException("Associated club not found."));
            if (club.isArchived()) {
                throw new IllegalStateException("Cannot link a study group to an archived club.");
            }
            if (!club.isMember(organizerId)) {
                throw new SecurityException("You must be a member of the club to create a study group linked to it.");
            }
        }
        validateDetails(courseTopic, meetingDateTime, venue, maxCapacity);
        Group group = new Group(title, courseTopic, description, meetingDateTime,
                venue, maxCapacity, organizerId, clubId);
        groups.saveAndFlush(group);
        participants.add(group.getId(), organizerId);
        return group;
    }

    public List<Group> getAllGroups() {
        return groups.findAll(Sort.by("id"));
    }

    public Optional<Group> getGroupById(Long id) {
        return id == null || id <= 0 ? Optional.empty() : groups.findById(id);
    }

    public int countUpcomingGroups() {
        return groups.countUpcomingOpen(LocalDateTime.now(BAGHDAD));
    }

    public List<Group> searchGroups(String keyword) {
        return searchGroups(keyword, null, false);
    }

    public List<Group> searchGroups(String keyword, Long clubId, boolean availableOnly) {
        String term = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        return groups.searchActive(LocalDateTime.now(BAGHDAD), term, clubId, availableOnly);
    }

    public boolean joinGroup(Long groupId, Long studentId) {
        requireExistingStudent(studentId);
        Group group = groupId == null || groupId <= 0 ? null : groups.lockById(groupId).orElse(null);
        if (group == null || !eligible(studentId, group.getClubId())) {
            return false;
        }
        return group.isJoinable(participants.count(groupId), LocalDateTime.now(BAGHDAD))
                && participants.add(groupId, studentId);
    }

    /** Joins an active study group under pessimistic row lock with explicit rejection reasons (US-08). */
    public void joinPortalGroup(Long groupId, Long studentId) {
        requireExistingStudent(studentId);
        Group group = lockVisibleGroup(groupId);
        LocalDateTime now = LocalDateTime.now(BAGHDAD);
        int occupied = participants.count(groupId);

        if (group.getStatus(occupied, now) == Group.GroupStatus.CANCELLED) {
            throw new IllegalStateException("This study group has been cancelled.");
        }
        if (!group.getMeetingDateTime().isAfter(now)) {
            throw new IllegalStateException("This study group meeting has already passed.");
        }
        if (group.getClubId() != null && !eligible(studentId, group.getClubId())) {
            throw new SecurityException("You must be a member of the associated club to join this study group.");
        }
        if (participants.isParticipant(groupId, studentId)) {
            throw new IllegalStateException("You are already a member of this study group.");
        }
        if (!group.hasAvailableSeat(occupied) || !participants.add(groupId, studentId)) {
            throw new IllegalStateException("This study group is full.");
        }
    }

    public boolean leaveGroup(Long groupId, Long studentId) {
        Group group = groupId == null || groupId <= 0 ? null : groups.lockById(groupId).orElse(null);
        if (group == null
                || group.getOrganizerId().equals(studentId)
                || !group.isActive(LocalDateTime.now(BAGHDAD))) {
            return false;
        }
        return participants.remove(groupId, studentId);
    }

    /** Leaves an active study group with explicit organizer and membership checks (US-08, US-10). */
    public void leavePortalGroup(Long groupId, Long studentId) {
        requireExistingStudent(studentId);
        Group group = lockVisibleGroup(groupId);
        if (group.getOrganizerId().equals(studentId)) {
            throw new IllegalStateException("Organizers cannot leave their own study group. Cancel the group instead.");
        }
        if (!group.isActive(LocalDateTime.now(BAGHDAD))) {
            throw new IllegalStateException("Only active upcoming study groups can be left.");
        }
        if (!participants.remove(groupId, studentId)) {
            throw new IllegalStateException("You are not a member of this study group.");
        }
    }

    public boolean editGroup(Long groupId, Long requesterId, String courseTopic,
            LocalDateTime meetingDateTime, String venue, int maxCapacity) {
        Group group = groupId == null || groupId <= 0 ? null : groups.lockById(groupId).orElse(null);
        if (!canManage(group, requesterId)) {
            return false;
        }
        validateDetails(courseTopic, meetingDateTime, venue, maxCapacity);
        int occupiedSeats = participants.count(groupId);
        if (maxCapacity < occupiedSeats) {
            throw new IllegalArgumentException("Capacity is below the participant count.");
        }
        group.updateDetails(courseTopic, meetingDateTime, venue, maxCapacity, occupiedSeats);
        groups.flush();
        return true;
    }

    /** Updates a study group under pessimistic lock for its organizer (US-10). */
    public void editPortalGroup(Long groupId, Long requesterId, String title, String courseTopic,
            String description, LocalDateTime meetingDateTime, String venue, int maxCapacity) {
        Group group = lockVisibleGroup(groupId);
        if (!group.getOrganizerId().equals(requesterId)) {
            throw new SecurityException("Only the study group organizer can edit this group.");
        }
        if (!group.isActive(LocalDateTime.now(BAGHDAD))) {
            throw new IllegalStateException("Only active upcoming study groups can be edited.");
        }
        validateDetails(courseTopic, meetingDateTime, venue, maxCapacity);
        int occupiedSeats = participants.count(groupId);
        if (maxCapacity < occupiedSeats) {
            throw new IllegalStateException("Capacity cannot be reduced below the current participant count.");
        }
        group.updateDetails(title, courseTopic, description, meetingDateTime, venue, maxCapacity, occupiedSeats);
        groups.flush();
    }

    public boolean cancelGroup(Long groupId, Long requesterId) {
        Group group = groupId == null || groupId <= 0 ? null : groups.lockById(groupId).orElse(null);
        if (!canManage(group, requesterId)) {
            return false;
        }
        group.cancel();
        groups.flush();
        return true;
    }

    /** Cancels an active study group on behalf of its organizer (US-10). */
    public void cancelPortalGroup(Long groupId, Long requesterId) {
        Group group = lockVisibleGroup(groupId);
        if (!group.getOrganizerId().equals(requesterId)) {
            throw new SecurityException("Only the organizer can cancel this study group.");
        }
        if (!group.isActive(LocalDateTime.now(BAGHDAD))) {
            throw new IllegalStateException("Only active upcoming study groups can be cancelled.");
        }
        group.cancel();
        groups.flush();
    }

    /** Lets the organizer remove a participant from an active group under the seat lock. */
    public boolean removeParticipant(Long groupId, Long requesterId, Long participantId) {
        Group group = groupId == null || groupId <= 0 ? null : groups.lockById(groupId).orElse(null);
        return canManage(group, requesterId) && !requesterId.equals(participantId)
                && participants.remove(groupId, participantId);
    }

    /** Removes an ordinary participant under row lock on behalf of the organizer (US-10 AC4). */
    public void removePortalParticipant(Long groupId, Long requesterId, Long participantId) {
        if (participantId == null || participantId <= 0) {
            throw new IllegalArgumentException("Participant ID must be positive.");
        }
        Group group = lockVisibleGroup(groupId);
        if (!group.getOrganizerId().equals(requesterId)) {
            throw new SecurityException("Only the organizer can remove participants from this study group.");
        }
        if (!group.isActive(LocalDateTime.now(BAGHDAD))) {
            throw new IllegalStateException("Participants can only be removed from active upcoming study groups.");
        }
        if (requesterId.equals(participantId)) {
            throw new IllegalStateException("Cannot remove the study group organizer.");
        }
        if (!participants.remove(groupId, participantId)) {
            throw new NoSuchElementException("Participant not found in this study group.");
        }
    }

    private Group lockVisibleGroup(Long groupId) {
        if (groupId == null || groupId <= 0) {
            throw new IllegalArgumentException("Group ID must be positive.");
        }
        Group group = groups.lockById(groupId)
                .orElseThrow(() -> new NoSuchElementException("Study group not found."));
        if (group.getStatus(0, LocalDateTime.now(BAGHDAD)) == Group.GroupStatus.ARCHIVED) {
            throw new NoSuchElementException("Study group not found.");
        }
        return group;
    }

    private void requireExistingStudent(Long studentId) {
        if (studentId == null || studentId <= 0) {
            throw new IllegalArgumentException("Student ID must be positive.");
        }
        if (!users.existsStudentById(studentId)) {
            throw new IllegalArgumentException("Student does not exist.");
        }
    }

    private boolean eligible(Long studentId, Long clubId) {
        return clubId == null || clubs.lockById(clubId)
                .map(club -> !club.isArchived() && club.isMember(studentId))
                .orElse(false);
    }

    private boolean canManage(Group group, Long requesterId) {
        return group != null
                && group.getOrganizerId().equals(requesterId)
                && group.isActive(LocalDateTime.now(BAGHDAD));
    }

    private void validateDetails(String topic, LocalDateTime time, String venue, int capacity) {
        if (topic == null || topic.isBlank() || venue == null || venue.isBlank()) {
            throw new IllegalArgumentException("Topic and venue are required.");
        }
        if (time == null || !time.isAfter(LocalDateTime.now(BAGHDAD))) {
            throw new IllegalArgumentException("Meeting time must be in the future.");
        }
        if (capacity < MIN_CAPACITY || capacity > MAX_CAPACITY) {
            throw new IllegalArgumentException("Capacity must be between 2 and 100.");
        }
    }
}
