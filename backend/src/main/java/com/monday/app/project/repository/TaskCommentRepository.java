package com.monday.app.project.repository;

import com.monday.app.project.entity.TaskComment;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class TaskCommentRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public TaskCommentRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<TaskComment> findByTaskId(UUID taskId) {
        String sql = "SELECT * FROM task_comments WHERE task_id = :taskId ORDER BY created_at ASC";
        return jdbc.query(sql, new MapSqlParameterSource("taskId", taskId), TaskCommentRowMapper.INSTANCE);
    }

    public Optional<TaskComment> findById(UUID id) {
        String sql = "SELECT * FROM task_comments WHERE id = :id";
        return jdbc.query(sql, new MapSqlParameterSource("id", id), TaskCommentRowMapper.INSTANCE)
                .stream()
                .findFirst();
    }

    public TaskComment save(TaskComment comment) {
        UUID id = comment.getId() != null ? comment.getId() : UUID.randomUUID();
        String sql = """
                INSERT INTO task_comments (id, task_id, user_id, author_name, content)
                VALUES (:id, :taskId, :userId, :authorName, :content)
                RETURNING *
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("taskId", comment.getTaskId())
                .addValue("userId", comment.getUserId())
                .addValue("authorName", comment.getAuthorName())
                .addValue("content", comment.getContent());
        return jdbc.queryForObject(sql, params, TaskCommentRowMapper.INSTANCE);
    }

    public TaskComment update(TaskComment comment) {
        String sql = """
                UPDATE task_comments
                SET content = :content
                WHERE id = :id
                RETURNING *
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", comment.getId())
                .addValue("content", comment.getContent());
        return jdbc.queryForObject(sql, params, TaskCommentRowMapper.INSTANCE);
    }

    public void deleteById(UUID id) {
        String sql = "DELETE FROM task_comments WHERE id = :id";
        jdbc.update(sql, new MapSqlParameterSource("id", id));
    }

    private static final class TaskCommentRowMapper implements RowMapper<TaskComment> {
        static final TaskCommentRowMapper INSTANCE = new TaskCommentRowMapper();

        @Override
        public TaskComment mapRow(ResultSet rs, int rowNum) throws SQLException {
            TaskComment comment = new TaskComment();
            comment.setId(UUID.fromString(rs.getString("id")));
            comment.setTaskId(UUID.fromString(rs.getString("task_id")));
            String userId = rs.getString("user_id");
            comment.setUserId(userId != null ? UUID.fromString(userId) : null);
            comment.setAuthorName(rs.getString("author_name"));
            comment.setContent(rs.getString("content"));
            comment.setCreatedAt(rs.getTimestamp("created_at").toInstant());
            comment.setUpdatedAt(rs.getTimestamp("updated_at").toInstant());
            return comment;
        }
    }
}
