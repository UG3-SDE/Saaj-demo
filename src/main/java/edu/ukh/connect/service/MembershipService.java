package edu.ukh.connect.service;

import edu.ukh.connect.model.Club;
import edu.ukh.connect.repository.ClubRepository;
import edu.ukh.connect.repository.UserRepository;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class MembershipService {
    private final ClubRepository clubs;
    private final UserRepository users;

    public MembershipService(ClubRepository clubs, UserRepository users) {
        this.clubs = Objects.requireNonNull(clubs);
        this.users = Objects.requireNonNull(users);
    }

    public boolean joinClub(Long studentId, Club club) {
        if (studentId == null || studentId <= 0 || club == null) {
            return false;
        }
        if (!users.existsStudentById(studentId)) {
            throw new IllegalArgumentException("Student does not exist.");
        }
        return clubs.tryAddUniqueMembership(studentId, club.getClubId())
                == ClubRepository.JoinStatus.ADDED;
    }

    public boolean leaveClub(Long studentId, Club club) {
        if (studentId == null || studentId <= 0 || club == null) {
            return false;
        }
        return clubs.removeMembership(studentId, club.getClubId());
    }

    public boolean isMember(Long studentId, Club club) {
        if (studentId == null || studentId <= 0 || club == null) {
            return false;
        }
        return clubs.findById(club.getClubId())
                .map(savedClub -> savedClub.isMember(studentId))
                .orElse(false);
    }
}
