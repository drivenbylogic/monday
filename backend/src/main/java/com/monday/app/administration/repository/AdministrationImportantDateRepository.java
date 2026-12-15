package com.monday.app.administration.repository;

import com.monday.app.administration.entity.AdministrationImportantDate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AdministrationImportantDateRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public AdministrationImportantDateRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public AdministrationImportantDate save(AdministrationImportantDate d) {
        UUID id = d.getId() != null ? d.getId() : UUID.randomUUID();
        d.setId(id);
        String sql = """
                INSERT INTO administration_important_dates (
                    id, title, description, date, date_type, person_id,
                    recurrence_type, recurrence_rule, reminder_lead_days, archived_at
                ) VALUES (
                    :id, :title, :description, :date, :dateType, :personId,
                    :recurrenceType, :recurrenceRule, :reminderLeadDays, :archivedAt
                ) RETURNING *
                """;
        return jdbc.queryForObject(sql, toParams(d), DateRowMapper.INSTANCE);
    }

    public AdministrationImportantDate update(AdministrationImportantDate d) {
        String sql = """
                UPDATE administration_important_dates SET
                    title = :title,
                    description = :description,
                    date = :date,
                    date_type = :dateType,
                    person_id = :personId,
                    recurrence_type = :recurrenceType,
                    recurrence_rule = :recurrenceRule,
                    reminder_lead_days = :reminderLeadDays,
                    archived_at = :archivedAt
                WHERE id = :id
                RETURNING *
                """;
        return jdbc.queryForObject(sql, toParams(d), DateRowMapper.INSTANCE);
    }

    public Optional<AdministrationImportantDate> findById(UUID id) {
        String sql = "SELECT * FROM administration_important_dates WHERE id = :id";
        return jdbc.query(sql, new MapSqlParameterSource("id", id), DateRowMapper.INSTANCE)
                .stream().findFirst();
    }

    public List<AdministrationImportantDate> findAll(boolean includeArchived) {
        String sql = includeArchived
                ? "SELECT * FROM administration_important_dates ORDER BY date ASC"
                : "SELECT * FROM administration_important_dates WHERE archived_at IS NULL ORDER BY date ASC";
        return jdbc.query(sql, DateRowMapper.INSTANCE);
    }

    public List<AdministrationImportantDate> findByPersonId(UUID personId, boolean includeArchived) {
        String sql = includeArchived
                ? """
                  SELECT DISTINCT d.* FROM administration_important_dates d
                  LEFT JOIN administration_important_date_people dp ON dp.important_date_id = d.id
                  WHERE d.person_id = :personId OR dp.person_id = :personId
                  ORDER BY d.date ASC
                  """
                : """
                  SELECT DISTINCT d.* FROM administration_important_dates d
                  LEFT JOIN administration_important_date_people dp ON dp.important_date_id = d.id
                  WHERE (d.person_id = :personId OR dp.person_id = :personId)
                    AND d.archived_at IS NULL
                  ORDER BY d.date ASC
                  """;
        return jdbc.query(sql, new MapSqlParameterSource("personId", personId), DateRowMapper.INSTANCE);
    }

    public List<AdministrationImportantDate> search(String query, String dateType, Boolean archived) {
        StringBuilder sql = new StringBuilder("SELECT * FROM administration_important_dates WHERE 1=1");
        MapSqlParameterSource params = new MapSqlParameterSource();

        if (archived != null && !archived) {
            sql.append(" AND archived_at IS NULL");
        } else if (archived != null) {
            sql.append(" AND archived_at IS NOT NULL");
        }

        if (dateType != null && !dateType.isBlank() && !"all".equalsIgnoreCase(dateType)) {
            sql.append(" AND date_type = :dateType");
            params.addValue("dateType", dateType);
        }

        if (query != null && !query.isBlank()) {
            sql.append(" AND (LOWER(title) LIKE :q OR LOWER(description) LIKE :q)");
            params.addValue("q", "%" + query.toLowerCase().trim() + "%");
        }

        sql.append(" ORDER BY date ASC");
        return jdbc.query(sql.toString(), params, DateRowMapper.INSTANCE);
    }

    public void archive(UUID id) {
        jdbc.update("UPDATE administration_important_dates SET archived_at = CURRENT_TIMESTAMP WHERE id = :id",
                new MapSqlParameterSource("id", id));
    }

    public void unarchive(UUID id) {
        jdbc.update("UPDATE administration_important_dates SET archived_at = NULL WHERE id = :id",
                new MapSqlParameterSource("id", id));
    }

    public void deleteById(UUID id) {
        jdbc.update("DELETE FROM administration_important_dates WHERE id = :id", new MapSqlParameterSource("id", id));
    }

    public int countAll() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM administration_important_dates WHERE archived_at IS NULL",
                new MapSqlParameterSource(), Integer.class);
        return count != null ? count : 0;
    }

    public String findPersonName(UUID personId) {
        if (personId == null) return null;
        String sql = "SELECT display_name FROM administration_people WHERE id = :personId";
        List<String> names = jdbc.query(sql, new MapSqlParameterSource("personId", personId), (rs, rowNum) -> rs.getString("display_name"));
        return names.isEmpty() ? null : names.get(0);
    }

    public record LinkedPerson(UUID id, String displayName) {}

    public void replaceLinkedPeople(UUID importantDateId, List<UUID> personIds) {
        if (importantDateId == null) return;
        jdbc.update("DELETE FROM administration_important_date_people WHERE important_date_id = :dateId",
                new MapSqlParameterSource("dateId", importantDateId));
        if (personIds == null || personIds.isEmpty()) {
            return;
        }
        List<UUID> distinctIds = personIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return;
        }
        String insertSql = """
                INSERT INTO administration_important_date_people (important_date_id, person_id)
                VALUES (:dateId, :personId)
                ON CONFLICT (important_date_id, person_id) DO NOTHING
                """;
        MapSqlParameterSource[] batch = distinctIds.stream()
                .map(pid -> new MapSqlParameterSource()
                        .addValue("dateId", importantDateId)
                        .addValue("personId", pid))
                .toArray(MapSqlParameterSource[]::new);
        jdbc.batchUpdate(insertSql, batch);
    }

    public Map<UUID, List<LinkedPerson>> findLinkedPeopleByDateIds(List<UUID> dateIds) {
        if (dateIds == null || dateIds.isEmpty()) {
            return Collections.emptyMap();
        }
        String sql = """
                SELECT dp.important_date_id, p.id AS person_id, p.display_name
                FROM administration_important_date_people dp
                JOIN administration_people p ON p.id = dp.person_id
                WHERE dp.important_date_id IN (:dateIds)
                ORDER BY dp.created_at ASC, p.display_name ASC
                """;
        Map<UUID, List<LinkedPerson>> result = new LinkedHashMap<>();
        jdbc.query(sql, new MapSqlParameterSource("dateIds", dateIds), rs -> {
            UUID dateId = UUID.fromString(rs.getString("important_date_id"));
            UUID personId = UUID.fromString(rs.getString("person_id"));
            String displayName = rs.getString("display_name");
            result.computeIfAbsent(dateId, k -> new ArrayList<>())
                    .add(new LinkedPerson(personId, displayName));
        });
        return result;
    }

    private MapSqlParameterSource toParams(AdministrationImportantDate d) {
        return new MapSqlParameterSource()
                .addValue("id", d.getId())
                .addValue("title", d.getTitle())
                .addValue("description", d.getDescription())
                .addValue("date", d.getDate())
                .addValue("dateType", d.getDateType())
                .addValue("personId", d.getPersonId())
                .addValue("recurrenceType", d.getRecurrenceType())
                .addValue("recurrenceRule", d.getRecurrenceRule())
                .addValue("reminderLeadDays", d.getReminderLeadDays())
                .addValue("archivedAt", d.getArchivedAt() != null ? Timestamp.from(d.getArchivedAt()) : null);
    }

    static final class DateRowMapper implements RowMapper<AdministrationImportantDate> {
        static final DateRowMapper INSTANCE = new DateRowMapper();

        @Override
        public AdministrationImportantDate mapRow(ResultSet rs, int rowNum) throws SQLException {
            String personIdStr = rs.getString("person_id");
            return new AdministrationImportantDate(
                    UUID.fromString(rs.getString("id")),
                    rs.getString("title"),
                    rs.getString("description"),
                    rs.getDate("date").toLocalDate(),
                    rs.getString("date_type"),
                    personIdStr != null ? UUID.fromString(personIdStr) : null,
                    rs.getString("recurrence_type"),
                    rs.getString("recurrence_rule"),
                    rs.getInt("reminder_lead_days"),
                    rs.getTimestamp("archived_at") != null ? rs.getTimestamp("archived_at").toInstant() : null,
                    rs.getTimestamp("created_at") != null ? rs.getTimestamp("created_at").toInstant() : Instant.now(),
                    rs.getTimestamp("updated_at") != null ? rs.getTimestamp("updated_at").toInstant() : Instant.now()
            );
        }
    }
}
