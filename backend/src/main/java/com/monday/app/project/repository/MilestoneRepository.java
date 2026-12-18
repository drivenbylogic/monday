package com.monday.app.project.repository;

import com.monday.app.project.entity.Milestone;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class MilestoneRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public MilestoneRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Milestone save(Milestone milestone) {
        UUID id = milestone.getId() != null ? milestone.getId() : UUID.randomUUID();
        String sql = """
                INSERT INTO milestones (id, project_id, name, description, status, priority, start_at, due_at, completed_at, archived, archived_at)
                VALUES (:id, :projectId, :name, :description, :status, :priority, :startAt, :dueAt, :completedAt, :archived, :archivedAt)
                RETURNING *
                """;
        return jdbc.queryForObject(sql, toParams(id, milestone), MilestoneRowMapper.INSTANCE);
    }

    public Milestone update(Milestone milestone) {
        String sql = """
                UPDATE milestones SET
                    name = :name,
                    description = :description,
                    status = :status,
                    priority = :priority,
                    start_at = :startAt,
                    due_at = :dueAt,
                    completed_at = :completedAt,
                    archived = :archived,
                    archived_at = :archivedAt
                WHERE id = :id
                RETURNING *
                """;
        return jdbc.queryForObject(sql, toParams(milestone.getId(), milestone), MilestoneRowMapper.INSTANCE);
    }

    public Optional<Milestone> findById(UUID id) {
        String sql = "SELECT * FROM milestones WHERE id = :id";
        return jdbc.query(sql, new MapSqlParameterSource("id", id), MilestoneRowMapper.INSTANCE)
                .stream().findFirst();
    }

    public List<Milestone> findAll() {
        String sql = "SELECT * FROM milestones ORDER BY due_at ASC NULLS LAST, created_at";
        return jdbc.query(sql, MilestoneRowMapper.INSTANCE);
    }

    public List<Milestone> findByProjectId(UUID projectId) {
        String sql = "SELECT * FROM milestones WHERE project_id = :projectId ORDER BY due_at, created_at";
        return jdbc.query(sql, new MapSqlParameterSource("projectId", projectId), MilestoneRowMapper.INSTANCE);
    }

    public List<Milestone> findImpendingMilestones(Instant targetDate) {
        Instant startOfToday = java.time.LocalDate.now(java.time.ZoneOffset.UTC)
                .atStartOfDay(java.time.ZoneOffset.UTC)
                .toInstant();
        return findImpendingMilestones(startOfToday, targetDate);
    }

    public List<Milestone> findImpendingMilestones(Instant fromDate, Instant targetDate) {
        String sql = """
                SELECT * FROM milestones
                WHERE due_at >= :fromDate
                  AND due_at <= :targetDate
                  AND archived = FALSE
                  AND status NOT IN ('COMPLETED', 'CANCELLED')
                ORDER BY due_at ASC NULLS LAST
                """;
        return jdbc.query(
                sql,
                new MapSqlParameterSource()
                        .addValue("fromDate", Timestamp.from(fromDate))
                        .addValue("targetDate", Timestamp.from(targetDate)),
                MilestoneRowMapper.INSTANCE
        );
    }

    public List<Milestone> findPastIncompleteMilestones(Instant beforeDate) {
        String sql = """
                SELECT * FROM milestones
                WHERE due_at < :beforeDate
                  AND archived = FALSE
                  AND status NOT IN ('COMPLETED', 'CANCELLED')
                ORDER BY due_at DESC NULLS LAST
                """;
        return jdbc.query(
                sql,
                new MapSqlParameterSource("beforeDate", Timestamp.from(beforeDate)),
                MilestoneRowMapper.INSTANCE
        );
    }

    public int countActiveMilestones() {
        String sql = "SELECT COUNT(*) FROM milestones WHERE archived = FALSE AND status NOT IN ('COMPLETED', 'CANCELLED')";
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource(), Integer.class);
        return count != null ? count : 0;
    }

    public void deleteById(UUID id) {
        jdbc.update("DELETE FROM milestones WHERE id = :id", new MapSqlParameterSource("id", id));
    }

    public void deleteByProjectId(UUID projectId) {
        jdbc.update("DELETE FROM milestones WHERE project_id = :projectId", new MapSqlParameterSource("projectId", projectId));
    }

    public Optional<Milestone> findNextByProjectId(UUID projectId) {
        String sql = """
                SELECT * FROM milestones
                WHERE project_id = :projectId
                  AND archived = FALSE
                  AND status NOT IN ('COMPLETED', 'CANCELLED')
                ORDER BY due_at ASC NULLS LAST
                LIMIT 1
                """;
        return jdbc.query(sql, new MapSqlParameterSource("projectId", projectId), MilestoneRowMapper.INSTANCE)
                .stream().findFirst();
    }

    public java.util.Map<UUID, Milestone> findNextMilestonesByProjectIds(java.util.Collection<UUID> projectIds) {
        if (projectIds == null || projectIds.isEmpty()) return java.util.Collections.emptyMap();
        String sql = """
                SELECT DISTINCT ON (project_id) *
                FROM milestones
                WHERE project_id IN (:projectIds)
                  AND archived = FALSE
                  AND status NOT IN ('COMPLETED', 'CANCELLED')
                ORDER BY project_id, due_at ASC NULLS LAST, id
                """;
        java.util.List<Milestone> list = jdbc.query(sql, new MapSqlParameterSource("projectIds", projectIds), MilestoneRowMapper.INSTANCE);
        return list.stream().filter(m -> m.getProjectId() != null)
                .collect(java.util.stream.Collectors.toMap(Milestone::getProjectId, m -> m, (m1, m2) -> m1));
    }

    public java.util.List<Milestone> findByProjectIds(java.util.Collection<UUID> projectIds) {
        if (projectIds == null || projectIds.isEmpty()) return java.util.Collections.emptyList();
        String sql = "SELECT * FROM milestones WHERE project_id IN (:projectIds) ORDER BY due_at ASC NULLS LAST";
        return jdbc.query(sql, new MapSqlParameterSource("projectIds", projectIds), MilestoneRowMapper.INSTANCE);
    }

    private MapSqlParameterSource toParams(UUID id, Milestone m) {
        return new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("projectId", m.getProjectId())
                .addValue("name", m.getName())
                .addValue("description", m.getDescription())
                .addValue("status", m.getStatus())
                .addValue("priority", m.getPriority())
                .addValue("startAt", m.getStartAt() != null ? Timestamp.from(m.getStartAt()) : null)
                .addValue("dueAt", m.getDueAt() != null ? Timestamp.from(m.getDueAt()) : null)
                .addValue("completedAt", m.getCompletedAt() != null ? Timestamp.from(m.getCompletedAt()) : null)
                .addValue("archived", m.isArchived())
                .addValue("archivedAt", m.getArchivedAt() != null ? Timestamp.from(m.getArchivedAt()) : null);
    }

    static final class MilestoneRowMapper implements RowMapper<Milestone> {
        static final MilestoneRowMapper INSTANCE = new MilestoneRowMapper();

        @Override
        public Milestone mapRow(ResultSet rs, int rowNum) throws SQLException {
            return new Milestone(
                    UUID.fromString(rs.getString("id")),
                    UUID.fromString(rs.getString("project_id")),
                    rs.getString("name"),
                    rs.getString("description"),
                    rs.getString("status"),
                    rs.getString("priority"),
                    rs.getTimestamp("start_at") != null ? rs.getTimestamp("start_at").toInstant() : null,
                    rs.getTimestamp("due_at") != null ? rs.getTimestamp("due_at").toInstant() : null,
                    rs.getTimestamp("completed_at") != null ? rs.getTimestamp("completed_at").toInstant() : null,
                    rs.getBoolean("archived"),
                    rs.getTimestamp("archived_at") != null ? rs.getTimestamp("archived_at").toInstant() : null,
                    rs.getTimestamp("created_at").toInstant(),
                    rs.getTimestamp("updated_at").toInstant()
            );
        }
    }
}
