package com.monday.app.project.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.monday.app.project.entity.Task;
import com.monday.app.project.entity.TaskComment;
import com.monday.app.project.service.TaskCommentService;
import com.monday.app.project.service.TaskService;
import com.monday.app.shared.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TaskControllerTest {

    private MockMvc mockMvc;
    private TaskService taskService;
    private TaskCommentService taskCommentService;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        taskService = mock(TaskService.class);
        taskCommentService = mock(TaskCommentService.class);
        objectMapper = new ObjectMapper().findAndRegisterModules();
        mockMvc = MockMvcBuilders.standaloneSetup(new TaskController(taskService, taskCommentService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void putUpdateTask_withOnlyStatus_returnsOk() throws Exception {
        UUID taskId = UUID.randomUUID();
        Task updatedTask = new Task();
        updatedTask.setId(taskId);
        updatedTask.setTitle("Important Task");
        updatedTask.setStatus("COMPLETED");

        when(taskService.update(eq(taskId), any(Task.class))).thenReturn(updatedTask);

        String payload = """
                {
                    "status": "COMPLETED"
                }
                """;

        mockMvc.perform(put("/api/v1/tasks/" + taskId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(taskId.toString()))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.title").value("Important Task"));

        verify(taskService).update(eq(taskId), any(Task.class));
    }

    @Test
    void patchTask_withOnlyStatus_returnsOk() throws Exception {
        UUID taskId = UUID.randomUUID();
        Task updatedTask = new Task();
        updatedTask.setId(taskId);
        updatedTask.setTitle("Important Task");
        updatedTask.setStatus("COMPLETED");

        when(taskService.update(eq(taskId), any(Task.class))).thenReturn(updatedTask);

        String payload = """
                {
                    "status": "COMPLETED"
                }
                """;

        mockMvc.perform(patch("/api/v1/tasks/" + taskId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(taskId.toString()))
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        verify(taskService).update(eq(taskId), any(Task.class));
    }

    @Test
    void deleteTask_validId_returnsNoContent() throws Exception {
        UUID taskId = UUID.randomUUID();
        doNothing().when(taskService).delete(taskId);

        mockMvc.perform(delete("/api/v1/tasks/" + taskId))
                .andExpect(status().isNoContent());

        verify(taskService).delete(taskId);
    }

    @Test
    void getSubtasks_returnsSubtasks() throws Exception {
        UUID parentId = UUID.randomUUID();
        Task sub = new Task();
        sub.setId(UUID.randomUUID());
        sub.setParentTaskId(parentId);
        sub.setTitle("Subtask 1");
        sub.setStatus("PENDING");

        when(taskService.getOccurrences(parentId)).thenReturn(List.of(sub));

        mockMvc.perform(get("/api/v1/tasks/" + parentId + "/subtasks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Subtask 1"))
                .andExpect(jsonPath("$[0].parentTaskId").value(parentId.toString()));
    }

    @Test
    void createAndListComments_returnsCreatedAndOk() throws Exception {
        UUID taskId = UUID.randomUUID();
        UUID commentId = UUID.randomUUID();
        TaskComment comment = new TaskComment(
                commentId, taskId, null, "Executive", "Looks good!", Instant.now(), Instant.now());

        when(taskCommentService.createComment(taskId, "Looks good!")).thenReturn(comment);
        when(taskCommentService.getComments(taskId)).thenReturn(List.of(comment));

        mockMvc.perform(post("/api/v1/tasks/" + taskId + "/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Looks good!\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.content").value("Looks good!"));

        mockMvc.perform(get("/api/v1/tasks/" + taskId + "/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].authorName").value("Executive"));
    }
}

