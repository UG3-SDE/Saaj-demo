package edu.ukh.connect.model;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Locale;

/**
 * Represents a student registered on UKH Connect.
 *
 * Extends User and stores student-specific profile information.
 */
@Entity
@Table(name = "students")
public class Student extends User {

    private static final int MAX_DEPARTMENT_LENGTH = 100;
    private static final int MAX_STUDY_YEAR = 6;
    private static final int MAX_LIST_SIZE = 20;
    private static final int MAX_LIST_ITEM_LENGTH = 50;

    /** Fields approved for disclosure to other signed-in students. */
    public record PublicProfile(String id, String displayName, String department,
            Integer yearOfStudy, List<String> courses, List<String> interests) {
    }

    /** Projects an immutable view of fields visible to peers. */
    public PublicProfile toPublicProfile() {
        return new PublicProfile(getUserId().toString(), getDisplayName(), department, yearOfStudy,
                List.copyOf(courses), List.copyOf(interests));
    }

    /** Validates the entire edit before changing any field. */
    public void updateProfile(String name, String department, Integer year,
            List<String> courses, List<String> interests) {
        Student checked = new Student(name, department, year, courses, interests);
        setDisplayName(checked.getDisplayName());
        this.department = checked.department;
        this.yearOfStudy = checked.yearOfStudy;
        this.courses.clear();
        this.courses.addAll(checked.courses);
        this.interests.clear();
        this.interests.addAll(checked.interests);
    }

    protected Student() {
    }

    private String department;
    private Integer yearOfStudy;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "student_courses", joinColumns = @JoinColumn(name = "user_id"))
    @OrderColumn(name = "position")
    @Column(name = "value")
    private List<String> courses;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "student_interests", joinColumns = @JoinColumn(name = "user_id"))
    @OrderColumn(name = "position")
    @Column(name = "value")
    private List<String> interests;

    /**
     * Creates a student with their profile information.
     *
     * @param userId unique user identifier
     * @param displayName student's display name
     * @param department student's department
     * @param yearOfStudy student's current study year
     * @param courses student's courses
     * @param interests student's interest tags
     */
    public Student(
            Long userId,
            String displayName,
            String department,
            Integer yearOfStudy,
            List<String> courses,
            List<String> interests) {

        this(displayName, department, yearOfStudy, courses, interests);
        assignUserId(userId);
    }

    /** Creates a student profile with a database-generated identity. */
    public Student(String displayName, String department, Integer yearOfStudy,
            List<String> courses, List<String> interests) {
        super(displayName);

        setDepartment(department);
        setYearOfStudy(yearOfStudy);
        setCourses(courses);
        setInterests(interests);
    }

    /**
     * Returns the student's department.
     *
     * @return department
     */
    public String getDepartment() {
        return department;
    }

    /**
     * Returns the student's study year.
     *
     * @return year of study
     */
    public Integer getYearOfStudy() {
        return yearOfStudy;
    }

    /**
     * Returns the student's courses.
     *
     * @return a copy of the courses list
     */
    public List<String> getCourses() {
        return new ArrayList<>(courses);
    }

    /**
     * Returns the student's interests.
     *
     * @return a copy of the interests list
     */
    public List<String> getInterests() {
        return new ArrayList<>(interests);
    }

    /**
     * Updates the student's department.
     *
     * @param department new department
     */
    public void setDepartment(String department) {

        if (department == null || department.isBlank() || department.trim().length() > MAX_DEPARTMENT_LENGTH) {
            throw new IllegalArgumentException(
                "Department must contain 1 to 100 characters."
            );
        }

        this.department = department.trim();
    }

    /**
     * Updates the student's year of study.
     *
     * @param yearOfStudy new study year
     */
    public void setYearOfStudy(Integer yearOfStudy) {

        if (yearOfStudy == null || yearOfStudy <= 0 || yearOfStudy > MAX_STUDY_YEAR) {
            throw new IllegalArgumentException(
                "Year of study must be between 1 and 6."
            );
        }

        this.yearOfStudy = yearOfStudy;
    }

    /**
     * Updates the student's courses.
     *
     * @param courses new course list
     */
    public void setCourses(List<String> courses) {

        this.courses = validateList(courses, "Courses");
    }

    /**
     * Updates the student's interests.
     *
     * @param interests new interest list
     */
    public void setInterests(List<String> interests) {

        this.interests = validateList(interests, "Interests");
    }

    /**
     * Validates and copies a list of profile values.
     *
     * @param values list to validate
     * @param fieldName name of the field
     * @return validated list
     */
    private List<String> validateList(
            List<String> values,
            String fieldName) {

        if (values == null) {
            throw new IllegalArgumentException(
                fieldName + " cannot be null."
            );
        }

        List<String> validatedValues = new ArrayList<>();

        if (values.size() > MAX_LIST_SIZE) {
            throw new IllegalArgumentException(fieldName + " may contain at most 20 entries.");
        }
        var seen = new HashSet<String>();
        for (String value : values) {

            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException(
                    fieldName + " cannot contain empty values."
                );
            }

            String trimmed = value.trim();
            if (trimmed.length() > MAX_LIST_ITEM_LENGTH) {
                throw new IllegalArgumentException(fieldName + " entries may contain at most 50 characters.");
            }
            if (seen.add(trimmed.toLowerCase(Locale.ROOT))) {
                validatedValues.add(trimmed);
            }
        }

        return validatedValues;
    }
}
