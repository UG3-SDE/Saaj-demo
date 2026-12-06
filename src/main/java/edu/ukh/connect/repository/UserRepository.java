package edu.ukh.connect.repository;

import edu.ukh.connect.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Stores and retrieves User records in PostgreSQL. */
public interface UserRepository extends JpaRepository<User, Long> {

    /** Checks whether a registered student profile exists for the given user ID. */
    @Query("select count(s) > 0 from Student s where s.userId = :userId")
    boolean existsStudentById(@Param("userId") Long userId);
}
