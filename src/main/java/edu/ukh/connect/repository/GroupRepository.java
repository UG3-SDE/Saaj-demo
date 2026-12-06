package edu.ukh.connect.repository;

import edu.ukh.connect.model.Group;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Stores and retrieves Group records in PostgreSQL. */
public interface GroupRepository extends JpaRepository<Group, Long> {

    /** Locks the group until the surrounding transaction completes. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from StudyGroup g where g.id = :id")
    Optional<Group> lockById(@Param("id") Long id);

    /** Filters upcoming active study groups directly in PostgreSQL without N+1 queries. */
    @Query(value = """
            select g.* from study_groups g
            where g.status = 'OPEN'
              and g.meeting_date_time > :now
              and (cast(:clubId as bigint) is null or g.club_id = cast(:clubId as bigint))
              and (not :availableOnly or (select count(*) from group_participants p where p.group_id = g.id) < g.max_capacity)
              and (:term = ''
                   or strpos(lower(coalesce(g.title, '')), :term) > 0
                   or strpos(lower(g.course_topic), :term) > 0
                   or strpos(lower(g.venue), :term) > 0)
            order by g.meeting_date_time asc, g.id asc
            """, nativeQuery = true)
    List<Group> searchActive(@Param("now") LocalDateTime now,
                             @Param("term") String term,
                             @Param("clubId") Long clubId,
                             @Param("availableOnly") boolean availableOnly);

    /** Counts upcoming open study groups directly in PostgreSQL. */
    @Query(value = """
            select count(*) from study_groups g
            where g.status = 'OPEN' and g.meeting_date_time > :now
            """, nativeQuery = true)
    int countUpcomingOpen(@Param("now") LocalDateTime now);
}
