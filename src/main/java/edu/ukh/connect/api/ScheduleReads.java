package edu.ukh.connect.api;

import edu.ukh.connect.api.PortalReads.Page;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Bounded, indexed SQL read projections for UKH lecture schedules. */
@Repository
public class ScheduleReads {

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");
    private static final List<String> ACADEMIC_DAYS = List.of("Sat", "Sun", "Mon", "Tue", "Wed", "Thu");
    private static final Map<String, Integer> LEVEL_RANK = Map.ofEntries(
            Map.entry("FND", 1),
            Map.entry("UGI", 2),
            Map.entry("UGII", 3),
            Map.entry("UGIII", 4),
            Map.entry("UGIV", 5),
            Map.entry("UGV", 6),
            Map.entry("HD", 7),
            Map.entry("PGI", 8),
            Map.entry("PGII", 9),
            Map.entry("PhD", 10),
            Map.entry("PhD-PGI", 11),
            Map.entry("PhD Mid-Year Intake", 12)
    );

    public record LevelOption(String level, List<String> majors) {}
    public record DepartmentOption(String code, String name, List<LevelOption> levels) {}
    public record ScheduleMeta(String termLabel, List<String> days,
                               List<DepartmentOption> departments, long totalSessions) {}
    public record LectureSessionView(String id, String departmentCode, String departmentName,
                                     String level, String major, String moduleCode, String moduleName,
                                     String credits, String day, String startTime, String endTime,
                                     String room, String moduleLeader, boolean byAppointment) {}

    private final JdbcTemplate sql;

    ScheduleReads(JdbcTemplate sql) {
        this.sql = sql;
    }

    public ScheduleMeta meta() {
        record HierarchyRow(String deptCode, String deptName, String level, String major) {}
        List<HierarchyRow> rows = sql.query("""
                select distinct department_code, department_name, academic_level, major_section
                from lecture_sessions
                order by department_code, academic_level, major_section
                """, (rs, row) -> new HierarchyRow(
                rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)));

        Long total = sql.queryForObject("select count(*) from lecture_sessions", Long.class);
        List<String> terms = sql.queryForList("select term_label from lecture_sessions limit 1", String.class);
        String termLabel = terms.isEmpty() ? "AY26-27 Semester I (V-08)" : terms.getFirst();

        Map<String, String> deptNames = new LinkedHashMap<>();
        Map<String, Map<String, Set<String>>> tree = new LinkedHashMap<>();
        for (HierarchyRow row : rows) {
            deptNames.putIfAbsent(row.deptCode(), row.deptName());
            tree.computeIfAbsent(row.deptCode(), k -> new LinkedHashMap<>())
                    .computeIfAbsent(row.level(), k -> new LinkedHashSet<>())
                    .add(row.major());
        }

        List<DepartmentOption> departments = new ArrayList<>();
        for (var entry : tree.entrySet()) {
            String code = entry.getKey();
            List<LevelOption> levels = entry.getValue().entrySet().stream()
                    .sorted(Comparator.comparingInt((Map.Entry<String, Set<String>> e) ->
                            LEVEL_RANK.getOrDefault(e.getKey(), 99))
                            .thenComparing(Map.Entry::getKey))
                    .map(e -> new LevelOption(e.getKey(), List.copyOf(e.getValue())))
                    .toList();
            departments.add(new DepartmentOption(code, deptNames.get(code), levels));
        }

        return new ScheduleMeta(termLabel, ACADEMIC_DAYS, List.copyOf(departments), total == null ? 0L : total);
    }

    public Page<LectureSessionView> sessions(Long actorId, boolean mine, String department,
                                             String level, String major, String day,
                                             String search, int page, int size) {
        if (page < 0 || page > 100_000 || size < 1 || size > 300) {
            throw new IllegalArgumentException("Page must be nonnegative and size must be between 1 and 300.");
        }
        String safeDept = clean(department);
        String safeLevel = clean(level);
        String safeMajor = clean(major);
        String safeDay = clean(day);
        String safeSearch = clean(search);

        String dayClause = "";
        List<Object> params = new ArrayList<>();
        if (mine) {
            params.add(actorId);
        }
        params.add(safeDept);
        params.add(safeDept);
        params.add(safeLevel);
        params.add(safeLevel);
        params.add(safeMajor);
        params.add(safeMajor);

        if (!safeDay.isEmpty()) {
            if ("appointment".equalsIgnoreCase(safeDay)) {
                dayClause = " and s.by_appointment = true";
            } else {
                String canonicalDay = ACADEMIC_DAYS.stream()
                        .filter(d -> d.equalsIgnoreCase(safeDay))
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("Invalid day filter."));
                dayClause = " and s.day_of_week = ?";
                params.add(canonicalDay);
            }
        }

        params.add(safeSearch);
        params.add(safeSearch);
        params.add(safeSearch);
        params.add(safeSearch);
        params.add(safeSearch);

        String mineClause = mine ? """
                and exists (
                    select 1 from student_courses sc
                    where sc.user_id = ?
                      and (
                          (s.module_code <> '' and (lower(sc.value) = lower(s.module_code)
                              or strpos(lower(sc.value), lower(s.module_code)) > 0))
                          or strpos(lower(s.module_name), lower(sc.value)) > 0
                      )
                )
                """ : "";

        String query = """
                select s.id, s.department_code, s.department_name, s.academic_level, s.major_section,
                       s.module_code, s.module_name, s.credits, s.day_of_week, s.start_time, s.end_time,
                       s.room, s.module_leader, s.by_appointment
                from lecture_sessions s
                where 1 = 1
                """ + mineClause + """
                  and (? = '' or lower(s.department_code) = lower(?))
                  and (? = '' or lower(s.academic_level) = lower(?))
                  and (? = '' or lower(s.major_section) = lower(?))
                """ + dayClause + """
                  and (? = ''
                       or strpos(lower(s.module_code), lower(?)) > 0
                       or strpos(lower(s.module_name), lower(?)) > 0
                       or strpos(lower(s.room), lower(?)) > 0
                       or strpos(lower(s.module_leader), lower(?)) > 0)
                order by case s.day_of_week
                             when 'Sat' then 1
                             when 'Sun' then 2
                             when 'Mon' then 3
                             when 'Tue' then 4
                             when 'Wed' then 5
                             when 'Thu' then 6
                             else 7
                         end,
                         s.start_time nulls last,
                         s.module_code,
                         s.id
                limit ? offset ?
                """;

        Object[] args = Arrays.copyOf(params.toArray(), params.size() + 2);
        args[params.size()] = size + 1;
        args[params.size() + 1] = (long) page * size;

        List<LectureSessionView> rows = sql.query(query, ScheduleReads::mapSession, args);
        return new Page<>(List.copyOf(rows.subList(0, Math.min(size, rows.size()))), rows.size() > size);
    }

    private static LectureSessionView mapSession(ResultSet rs, int row) throws SQLException {
        LocalTime start = rs.getObject("start_time", LocalTime.class);
        LocalTime end = rs.getObject("end_time", LocalTime.class);
        return new LectureSessionView(
                rs.getString("id"),
                rs.getString("department_code"),
                rs.getString("department_name"),
                rs.getString("academic_level"),
                rs.getString("major_section"),
                rs.getString("module_code"),
                rs.getString("module_name"),
                rs.getString("credits"),
                rs.getString("day_of_week"),
                start == null ? null : start.format(HH_MM),
                end == null ? null : end.format(HH_MM),
                rs.getString("room"),
                rs.getString("module_leader"),
                rs.getBoolean("by_appointment")
        );
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
