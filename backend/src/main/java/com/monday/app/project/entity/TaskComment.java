package com.monday.app.project.entity;

import java.time.Instant;
import java.util.UUID;

public final class TaskComment {

    private UUID id;
    private UUID taskId;
    private UUID userId;
    private String authorName;
    private String content;
    private Instant createdAt;
    private Instant updatedAt;

    public TaskComment() {}

    public TaskComment(UUID id, UUID taskId, UUID userId, String authorName, String content,
                       Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.taskId = taskId;
        this.userId = userId;
        this.authorName = authorName;
        this.content = content;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getTaskId() { return taskId; }
    public void setTaskId(UUID taskId) { this.taskId = taskId; }

    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }

    public String getAuthorName() { return authorName; }
    public void setAuthorName(String authorName) { this.authorName = authorName; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
