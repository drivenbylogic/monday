package com.monday.app.agenda.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Structured AI Daily Briefing DTO representing the 8 briefing sections:
 * 1. TODAY AT A GLANCE
 * 2. DAY PLAN (Time-Blocked Execution)
 * 3. PRIORITIES
 * 4. SCHEDULE
 * 5. PROJECTS AND TASKS
 * 6. FINANCES AND VEHICLES
 * 7. INTELLIGENCE
 * 8. NEXT ACTIONS
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BetaDailyBriefDto(
        @JsonProperty("todayAtAGlance")
        TodayAtAGlanceSection todayAtAGlance,

        @JsonProperty("dayPlan")
        List<DayPlanBlock> dayPlan,

        @JsonProperty("priorities")
        List<PriorityItem> priorities,

        @JsonProperty("schedule")
        List<ScheduleItem> schedule,

        @JsonProperty("projectsAndTasks")
        List<ProjectTaskItem> projectsAndTasks,

        @JsonProperty("financesAndVehicles")
        List<FinanceVehicleItem> financesAndVehicles,

        @JsonProperty("intelligence")
        List<IntelligenceItem> intelligence,

        @JsonProperty("nextActions")
        List<NextActionItem> nextActions
) {
    /** Backward-compatible 7-arg constructor for existing tests/cached payloads. */
    public BetaDailyBriefDto(
            TodayAtAGlanceSection todayAtAGlance,
            List<PriorityItem> priorities,
            List<ScheduleItem> schedule,
            List<ProjectTaskItem> projectsAndTasks,
            List<FinanceVehicleItem> financesAndVehicles,
            List<IntelligenceItem> intelligence,
            List<NextActionItem> nextActions
    ) {
        this(todayAtAGlance, null, priorities, schedule, projectsAndTasks, financesAndVehicles, intelligence, nextActions);
    }

    public record TodayAtAGlanceSection(
            String headline,
            String summary,
            String urgencyLevel, // NORMAL, ATTENTION, CRITICAL
            String keyFocus
    ) {}

    public record DayPlanBlock(
            String timeRange, // e.g., "14:00 - 15:00"
            String blockType, // EVENT, DEEP_WORK, TASK_EXECUTION, ADMIN_FINANCE, BREAK
            String title,
            String objective,
            String relatedEntityId,
            String priority // URGENT, HIGH, MEDIUM, NORMAL
    ) {}

    public record PriorityItem(
            String id,
            String title,
            String whyItMatters,
            String urgency, // URGENT, HIGH, MEDIUM
            String category, // TASK, PROJECT, FINANCE, VEHICLE, SCHEDULE, BLOCKER, CAREER, ADMIN
            String relatedEntityId,
            String actionLabel,
            Integer estimatedMinutes,
            String suggestedWindow,
            String concreteStep
    ) {
        public PriorityItem(
                String id,
                String title,
                String whyItMatters,
                String urgency,
                String category,
                String relatedEntityId,
                String actionLabel
        ) {
            this(id, title, whyItMatters, urgency, category, relatedEntityId, actionLabel, null, null, null);
        }
    }

    public record ScheduleItem(
            String id,
            String time,
            String title,
            String duration,
            boolean isConflict,
            String conflictWarning,
            String prepNotes
    ) {}

    public record ProjectTaskItem(
            String id,
            String title,
            String projectName,
            String itemType, // MILESTONE, BLOCKER, APPROACHING_DEADLINE, PROGRESS
            String deadline,
            String details
    ) {}

    public record FinanceVehicleItem(
            String id,
            String title,
            String type, // FINANCE, VEHICLE
            String amountOrImpact,
            String dueDate,
            String urgency, // HIGH, MEDIUM, LOW
            String status, // DUE_TODAY, OVERDUE, UPCOMING, EXPIRING
            String details
    ) {}

    public record IntelligenceItem(
            String id,
            String title,
            String whyItMatters,
            String sourceUrl,
            String sourceName,
            String areaOfInterest
    ) {}

    public record NextActionItem(
            int order,
            String action,
            String context,
            String category, // EXECUTION, FINANCIAL, FLEET, SCHEDULING, CAREER, ADMIN
            Integer estimatedMinutes,
            String when
    ) {
        public NextActionItem(int order, String action, String context, String category) {
            this(order, action, context, category, null, null);
        }
    }
}
