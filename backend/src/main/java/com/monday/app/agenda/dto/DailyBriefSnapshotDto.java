package com.monday.app.agenda.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Daily Brief input contract snapshot payload.
 * Assembles a compact, validated, and pruned snapshot of the user's relevant data across
 * operational modules before passing to the AI gateway or deterministic synthesizer.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DailyBriefSnapshotDto(
        @JsonProperty("brief_date")
        LocalDate briefDate,

        @JsonProperty("generated_at")
        Instant generatedAt,

        @JsonProperty("timezone")
        String timezone,

        @JsonProperty("current_time")
        String currentTime,

        @JsonProperty("time_of_day_phase")
        String timeOfDayPhase, // MORNING, AFTERNOON, EVENING, NIGHT

        @JsonProperty("capacity")
        CapacitySnapshot capacity,

        @JsonProperty("modules")
        ModulesSnapshot modules
) {
    /** Backward-compatible constructor for existing callers/tests. */
    public DailyBriefSnapshotDto(
            LocalDate briefDate,
            Instant generatedAt,
            String timezone,
            ModulesSnapshot modules
    ) {
        this(briefDate, generatedAt, timezone, null, null, null, modules);
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CapacitySnapshot(
            @JsonProperty("workday_minutes")
            int workdayMinutes,

            @JsonProperty("scheduled_event_minutes")
            int scheduledEventMinutes,

            @JsonProperty("remaining_available_minutes")
            int remainingAvailableMinutes,

            @JsonProperty("estimated_task_workload_minutes")
            int estimatedTaskWorkloadMinutes,

            @JsonProperty("is_overloaded")
            boolean isOverloaded,

            @JsonProperty("free_time_slots")
            List<FreeTimeSlot> freeTimeSlots
    ) {}

    public record FreeTimeSlot(
            @JsonProperty("start")
            String start,

            @JsonProperty("end")
            String end,

            @JsonProperty("duration_minutes")
            int durationMinutes
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ModulesSnapshot(
            @JsonProperty("calendar")
            CalendarModule calendar,

            @JsonProperty("projects")
            ProjectsModule projects,

            @JsonProperty("tasks")
            TasksModule tasks,

            @JsonProperty("finances")
            FinancesModule finances,

            @JsonProperty("vehicles")
            VehiclesModule vehicles,

            @JsonProperty("intelligence")
            IntelligenceModule intelligence,

            @JsonProperty("administration")
            AdministrationModule administration,

            @JsonProperty("career")
            CareerModule career
    ) {
        public ModulesSnapshot(
                CalendarModule calendar,
                ProjectsModule projects,
                TasksModule tasks,
                FinancesModule finances,
                VehiclesModule vehicles,
                IntelligenceModule intelligence
        ) {
            this(calendar, projects, tasks, finances, vehicles, intelligence, null, null);
        }

        public ModulesSnapshot(
                CalendarModule calendar,
                ProjectsModule projects,
                TasksModule tasks,
                FinancesModule finances,
                VehiclesModule vehicles,
                IntelligenceModule intelligence,
                AdministrationModule administration
        ) {
            this(calendar, projects, tasks, finances, vehicles, intelligence, administration, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CalendarModule(
            @JsonProperty("availability")
            String availability, // AVAILABLE, UNAVAILABLE, INCOMPLETE

            @JsonProperty("events_today")
            List<EventBriefItem> eventsToday,

            @JsonProperty("upcoming_commitments")
            List<CalendarCommitmentBriefItem> upcomingCommitments
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record EventBriefItem(
            String id,
            String title,
            String startTime,
            String endTime,
            boolean isAllDay,
            String location,
            boolean hasConflict,
            String prepNotes,
            Boolean isPast
    ) {
        public EventBriefItem(
                String id,
                String title,
                String startTime,
                String endTime,
                boolean isAllDay,
                String location,
                boolean hasConflict,
                String prepNotes
        ) {
            this(id, title, startTime, endTime, isAllDay, location, hasConflict, prepNotes, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CalendarCommitmentBriefItem(
            String id,
            String title,
            String date,
            String time,
            String type
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ProjectsModule(
            @JsonProperty("availability")
            String availability,

            @JsonProperty("total_active_projects")
            Integer totalActiveProjects,

            @JsonProperty("total_blocked_items")
            Integer totalBlockedItems,

            @JsonProperty("deep_work_minutes_7d")
            Integer deepWorkMinutes7d,

            @JsonProperty("deep_work_sessions_7d")
            Integer deepWorkSessions7d,

            @JsonProperty("active_projects")
            List<ActiveProjectBriefItem> activeProjects,

            @JsonProperty("upcoming_milestones")
            List<UpcomingMilestoneBriefItem> upcomingMilestones,

            @JsonProperty("blocked_items")
            List<BlockedBriefItem> blockedItems
    ) {
        public ProjectsModule(
                String availability,
                List<ActiveProjectBriefItem> activeProjects,
                List<UpcomingMilestoneBriefItem> upcomingMilestones,
                List<BlockedBriefItem> blockedItems
        ) {
            this(availability, null, null, null, null, activeProjects, upcomingMilestones, blockedItems);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ActiveProjectBriefItem(
            String id,
            String name,
            String status,
            String healthStatus,
            double progressPercent,
            String keyCategory
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record UpcomingMilestoneBriefItem(
            String id,
            String projectId,
            String projectName,
            String title,
            LocalDate dueDate,
            String status
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record BlockedBriefItem(
            String id,
            String type, // TASK, MILESTONE, PROJECT
            String title,
            String projectName,
            String blockerReason
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TasksModule(
            @JsonProperty("availability")
            String availability,

            @JsonProperty("total_overdue_count")
            Integer totalOverdueCount,

            @JsonProperty("total_due_today_count")
            Integer totalDueTodayCount,

            @JsonProperty("total_in_progress_count")
            Integer totalInProgressCount,

            @JsonProperty("total_high_priority_count")
            Integer totalHighPriorityCount,

            @JsonProperty("total_estimated_minutes")
            Integer totalEstimatedMinutes,

            @JsonProperty("overdue")
            List<TaskBriefItem> overdue,

            @JsonProperty("due_today")
            List<TaskBriefItem> dueToday,

            @JsonProperty("in_progress")
            List<TaskBriefItem> inProgress,

            @JsonProperty("upcoming")
            List<TaskBriefItem> upcoming
    ) {
        public TasksModule(
                String availability,
                List<TaskBriefItem> overdue,
                List<TaskBriefItem> dueToday,
                List<TaskBriefItem> upcoming
        ) {
            this(availability, null, null, null, null, null, overdue, dueToday, null, upcoming);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TaskBriefItem(
            String id,
            String title,
            String projectName,
            LocalDate dueDate,
            String priority,
            Integer estimatedMinutes,
            Long daysOverdue,
            String status,
            String description,
            String milestoneName,
            Boolean isRecurring
    ) {
        public TaskBriefItem(
                String id,
                String title,
                String projectName,
                LocalDate dueDate,
                String priority,
                Integer estimatedMinutes,
                Long daysOverdue,
                String status
        ) {
            this(id, title, projectName, dueDate, priority, estimatedMinutes, daysOverdue, status, null, null, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record FinancesModule(
            @JsonProperty("availability")
            String availability,

            @JsonProperty("currency")
            String currency,

            @JsonProperty("total_overdue_count")
            Integer totalOverdueCount,

            @JsonProperty("total_due_today_count")
            Integer totalDueTodayCount,

            @JsonProperty("total_due_soon_count")
            Integer totalDueSoonCount,

            @JsonProperty("authoritative_metrics")
            Map<String, Object> authoritativeMetrics,

            @JsonProperty("upcoming_obligations")
            List<FinancialObligationBriefItem> upcomingObligations,

            @JsonProperty("budget_alerts")
            List<BudgetAlertBriefItem> budgetAlerts,

            @JsonProperty("credit_card_alerts")
            List<CreditCardAlertBriefItem> creditCardAlerts,

            @JsonProperty("upcoming_sips")
            List<SipBriefItem> upcomingSips
    ) {
        public FinancesModule(
                String availability,
                Map<String, Object> authoritativeMetrics,
                List<FinancialObligationBriefItem> upcomingObligations,
                List<BudgetAlertBriefItem> budgetAlerts
        ) {
            this(availability, "INR", null, null, null, authoritativeMetrics, upcomingObligations, budgetAlerts, null, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record FinancialObligationBriefItem(
            String id,
            String title,
            String amount,
            LocalDate dueDate,
            boolean isOverdue,
            String category,
            String urgency
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record BudgetAlertBriefItem(
            String category,
            String spent,
            String budgetLimit,
            double utilizationPercent,
            String alertMessage
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CreditCardAlertBriefItem(
            String id,
            String cardName,
            String currentBalance,
            String minAmountDue,
            LocalDate paymentDueDate,
            Double utilizationPercent,
            boolean autoPayEnabled
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SipBriefItem(
            String id,
            String name,
            String amount,
            Integer sipDay
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record VehiclesModule(
            @JsonProperty("availability")
            String availability,

            @JsonProperty("primary_vehicle_km")
            Integer primaryVehicleKm,

            @JsonProperty("upcoming_maintenance")
            List<VehicleMaintenanceBriefItem> upcomingMaintenance,

            @JsonProperty("expiring_documents")
            List<VehicleDocExpiryBriefItem> expiringDocuments,

            @JsonProperty("insurance_and_obligations")
            List<VehicleObligationBriefItem> insuranceAndObligations,

            @JsonProperty("pending_tasks")
            List<VehicleTaskBriefItem> pendingTasks
    ) {
        public VehiclesModule(
                String availability,
                List<VehicleMaintenanceBriefItem> upcomingMaintenance,
                List<VehicleDocExpiryBriefItem> expiringDocuments,
                List<VehicleObligationBriefItem> insuranceAndObligations
        ) {
            this(availability, null, upcomingMaintenance, expiringDocuments, insuranceAndObligations, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record VehicleMaintenanceBriefItem(
            String id,
            String vehicleName,
            String itemName,
            LocalDate nextDueAt,
            Integer nextDueKm,
            boolean isOverdue
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record VehicleDocExpiryBriefItem(
            String id,
            String vehicleName,
            String docType,
            String title,
            LocalDate expiryDate,
            long daysRemaining,
            boolean isExpired
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record VehicleObligationBriefItem(
            String id,
            String vehicleName,
            String title,
            String amount,
            LocalDate dueDate
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record VehicleTaskBriefItem(
            String id,
            String vehicleName,
            String title,
            String priority
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record IntelligenceModule(
            @JsonProperty("availability")
            String availability,

            @JsonProperty("articles")
            List<IntelligenceArticleBriefItem> articles
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record IntelligenceArticleBriefItem(
            String id,
            String title,
            String sourceName,
            String sourceUrl,
            String areaOfInterest,
            Instant publishedAt,
            String summarySnippet
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AdministrationModule(
            @JsonProperty("availability")
            String availability,

            @JsonProperty("pending_checklist_items_count")
            Integer pendingChecklistItemsCount,

            @JsonProperty("occasions_today")
            List<OccasionBriefItem> occasionsToday,

            @JsonProperty("upcoming_occasions")
            List<OccasionBriefItem> upcomingOccasions,

            @JsonProperty("upcoming_obligations")
            List<AdminObligationBriefItem> upcomingObligations,

            @JsonProperty("upcoming_appointments")
            List<AdminAppointmentBriefItem> upcomingAppointments
    ) {
        public AdministrationModule(
                String availability,
                List<OccasionBriefItem> occasionsToday,
                List<OccasionBriefItem> upcomingOccasions,
                List<AdminObligationBriefItem> upcomingObligations
        ) {
            this(availability, null, occasionsToday, upcomingOccasions, upcomingObligations, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record OccasionBriefItem(
            String id,
            String title,
            String dateType,
            String personName,
            LocalDate date,
            long daysRemaining
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AdminObligationBriefItem(
            String id,
            String name,
            String obligationType,
            String category,
            LocalDate nextDueDate,
            boolean isOverdue,
            String amount
    ) {
        public AdminObligationBriefItem(
                String id,
                String name,
                String obligationType,
                String category,
                LocalDate nextDueDate,
                boolean isOverdue
        ) {
            this(id, name, obligationType, category, nextDueDate, isOverdue, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AdminAppointmentBriefItem(
            String id,
            String title,
            Instant startAt,
            String location
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CareerModule(
            @JsonProperty("availability")
            String availability,

            @JsonProperty("plan_name")
            String planName,

            @JsonProperty("target_date")
            LocalDate targetDate,

            @JsonProperty("days_to_target")
            Long daysToTarget,

            @JsonProperty("progress_percent")
            double progressPercent,

            @JsonProperty("active_milestones")
            List<CareerMilestoneBriefItem> activeMilestones,

            @JsonProperty("upcoming_tasks")
            List<CareerTaskBriefItem> upcomingTasks
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CareerMilestoneBriefItem(
            String id,
            String name,
            LocalDate dueDate,
            String priority,
            double progressPercent
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CareerTaskBriefItem(
            String id,
            String title,
            String milestoneName,
            String priority,
            LocalDate dueDate
    ) {}
}
