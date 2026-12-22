package com.monday.app.project.service;

import com.monday.app.project.entity.TaskComment;
import com.monday.app.project.repository.TaskCommentRepository;
import com.monday.app.project.repository.TaskRepository;
import com.monday.app.security.MondayUserDetails;
import com.monday.app.security.SecurityUtils;
import com.monday.app.shared.exception.BusinessRuleException;
import com.monday.app.shared.exception.ResourceNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TaskCommentService {

    private final TaskCommentRepository commentRepository;
    private final TaskRepository taskRepository;

    public TaskCommentService(TaskCommentRepository commentRepository, TaskRepository taskRepository) {
        this.commentRepository = commentRepository;
        this.taskRepository = taskRepository;
    }

    @Transactional(readOnly = true)
    public List<TaskComment> getComments(UUID taskId) {
        taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task", taskId));
        return commentRepository.findByTaskId(taskId);
    }

    @Transactional
    public TaskComment createComment(UUID taskId, String content) {
        taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task", taskId));

        if (content == null || content.isBlank()) {
            throw new BusinessRuleException("COMMENT_CONTENT_REQUIRED", "Comment content cannot be empty");
        }

        TaskComment comment = new TaskComment();
        comment.setTaskId(taskId);
        comment.setUserId(SecurityUtils.getCurrentUserId().orElse(null));
        comment.setAuthorName(resolveAuthorName());
        comment.setContent(content.trim());
        return commentRepository.save(comment);
    }

    @Transactional
    public TaskComment updateComment(UUID taskId, UUID commentId, String content) {
        TaskComment existing = commentRepository.findById(commentId)
                .orElseThrow(() -> new ResourceNotFoundException("TaskComment", commentId));
        if (!existing.getTaskId().equals(taskId)) {
            throw new ResourceNotFoundException("TaskComment", commentId);
        }
        if (content == null || content.isBlank()) {
            throw new BusinessRuleException("COMMENT_CONTENT_REQUIRED", "Comment content cannot be empty");
        }
        existing.setContent(content.trim());
        return commentRepository.update(existing);
    }

    @Transactional
    public void deleteComment(UUID taskId, UUID commentId) {
        TaskComment existing = commentRepository.findById(commentId)
                .orElseThrow(() -> new ResourceNotFoundException("TaskComment", commentId));
        if (!existing.getTaskId().equals(taskId)) {
            throw new ResourceNotFoundException("TaskComment", commentId);
        }
        commentRepository.deleteById(commentId);
    }

    private String resolveAuthorName() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof MondayUserDetails details) {
            String username = details.getUsername();
            if (username != null && !username.isBlank()) {
                return username;
            }
        }
        return "Executive";
    }
}
