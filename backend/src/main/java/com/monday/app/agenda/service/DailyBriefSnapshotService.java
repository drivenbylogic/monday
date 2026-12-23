package com.monday.app.agenda.service;

import com.monday.app.administration.dto.ImportantDateDto;
import com.monday.app.administration.service.AdministrationImportantDateService;
import com.monday.app.agenda.dto.*;
import com.monday.app.intelligence.entity.Article;
import com.monday.app.intelligence.repository.ArticleRepository;
import com.monday.app.project.entity.Task;
import com.monday.app.project.repository.TaskRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Assembles the compact, bounded, and validated snapshot for the Daily Brief.
 * Adheres strictly to the Daily Brief input contract.
 */
@Service
public class DailyBriefSnapshotService {

    private static final Logger log = LoggerFactory.getLogger(DailyBriefSnapshotService.class);
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");
    private static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");
    private static final LocalTime WORKDAY_START = LocalTime.of(8, 0);
    private static final LocalTime WORKDAY_END = LocalTime.of(22, 0);

    private final HomeDashboardService dashboardService;
    private final ArticleRepository articleRepository;
    private final TaskRepository taskRepository;
    private AdministrationImportantDateService importantDateService;
    private Clock clock = Clock.system(IST_ZONE);

    @Autowired
    public DailyBriefSnapshotService(
            HomeDashboardService dashboardService,
            @Nullable ArticleRepository articleRepository,
            @Nullable TaskRepository taskRepository) {
        this.dashboardService = dashboardService;
        this.articleRepository = articleRepository;
        this.taskRepository = taskRepository;
    }

    @Autowired(required = false)
    public void setImportantDateService(AdministrationImportantDateService importantDateService) {
        this.importantDateService = importantDateService;
    }

    public void setClock(Clock clock) {
        this.clock = clock;
    }

    public DailyBriefSnapshotDto buildSnapshot(LocalDate date, ZoneId zoneId) {
        ZoneId istZone = IST_ZONE;
        ZonedDateTime nowZoned = clock.instant().atZone(istZone);
        if (date == null) {
            date = nowZoned.toLocalDate();
        }

        LocalTime currentLocalTime = nowZoned.toLocalTime();
        String currentTimeStr = currentLocalTime.format(TIME_FORMATTER);
        String timeOfDayPhase = resolveTimeOfDayPhase(currentLocalTime);

        HomeDashboardResponse dashboard = dashboardService.getDashboard(date, istZone);

        DailyBriefSnapshotDto.CapacitySnapshot capacity = buildCapacitySnapshot(dashboard, date, nowZoned, istZone);
        DailyBriefSnapshotDto.CalendarModule calendar = buildCalendarModule(dashboard, date, nowZoned.toInstant(),
                istZone);
        DailyBriefSnapshotDto.ProjectsModule projects = buildProjectsModule(dashboard, istZone);
        DailyBriefSnapshotDto.TasksModule tasks = buildTasksModule(dashboard, date, istZone);
        DailyBriefSnapshotDto.FinancesModule finances = buildFinancesModule(dashboard, date);
        DailyBriefSnapshotDto.VehiclesModule vehicles = buildVehiclesModule(dashboard);
        DailyBriefSnapshotDto.IntelligenceModule intelligence = buildIntelligenceModule(dashboard);
        DailyBriefSnapshotDto.AdministrationModule administration = buildAdministrationModule(dashboard, date);
        DailyBriefSnapshotDto.CareerModule career = buildCareerModule(dashboard);

        DailyBriefSnapshotDto.ModulesSnapshot modules = new DailyBriefSnapshotDto.ModulesSnapshot(
                calendar,
                projects,
                tasks,
                finances,
                vehicles,
                intelligence,
                administration,
                career);

        return new DailyBriefSnapshotDto(
                date,
                clock.instant(),
                istZone.getId(),
                currentTimeStr,
                timeOfDayPhase,
                capacity,
                modules);
    }

    private String resolveTimeOfDayPhase(LocalTime time) {
        int hour = time.getHour();
        if (hour >= 5 && hour < 12)
            return "MORNING";
        if (hour >= 12 && hour < 17)
            return "AFTERNOON";
        if (hour >= 17 && hour < 21)
            return "EVENING";
        return "NIGHT";
    }

    private DailyBriefSnapshotDto.CapacitySnapshot buildCapacitySnapshot(
            HomeDashboardResponse dashboard, LocalDate date, ZonedDateTime nowZoned, ZoneId zoneId) {
        int workdayMinutes = dashboard.capacity() != null ? dashboard.capacity().totalWorkDayMinutes() : 480;
        int scheduledMinutes = dashboard.capacity() != null ? dashboard.capacity().scheduledEventMinutes() : 0;
        int workloadMinutes = dashboard.capacity() != null ? dashboard.capacity().estimatedTaskWorkloadMinutes() : 0;

        // Compute remaining free time slots from now (or WORKDAY_START if earlier, or
        // WORKDAY_START if future date) to WORKDAY_END
        LocalTime planningStart = date.equals(nowZoned.toLocalDate())
                ? (nowZoned.toLocalTime().isAfter(WORKDAY_START) ? roundUpToNextQuarterHour(nowZoned.toLocalTime())
                        : WORKDAY_START)
                : WORKDAY_START;

        List<DailyBriefSnapshotDto.FreeTimeSlot> freeSlots = new ArrayList<>();
        int remainingAvailableMinutes = 0;

        if (planningStart.isBefore(WORKDAY_END)) {
            List<LocalTime[]> busyIntervals = new ArrayList<>();
            if (dashboard.schedule() != null && dashboard.schedule().eventsToday() != null) {
                for (EventSummaryDto e : dashboard.schedule().eventsToday()) {
                    if (e.allDay() || e.startAt() == null || e.endAt() == null)
                        continue;
                    ZonedDateTime evStartZ = e.startAt().atZone(zoneId);
                    ZonedDateTime evEndZ = e.endAt().atZone(zoneId);
                    if (!evEndZ.toLocalDate().isBefore(date) && !evStartZ.toLocalDate().isAfter(date)) {
                        LocalTime s = evStartZ.toLocalDate().isBefore(date) ? LocalTime.MIN : evStartZ.toLocalTime();
                        LocalTime end = evEndZ.toLocalDate().isAfter(date) ? WORKDAY_END : evEndZ.toLocalTime();
                        if (end.isAfter(planningStart) && s.isBefore(WORKDAY_END)) {
                            busyIntervals.add(new LocalTime[] {
                                    s.isBefore(planningStart) ? planningStart : s,
                                    end.isAfter(WORKDAY_END) ? WORKDAY_END : end
                            });
                        }
                    }
                }
            }
            busyIntervals.sort(Comparator.comparing(a -> a[0]));

            LocalTime cursor = planningStart;
            for (LocalTime[] interval : busyIntervals) {
                if (interval[0].isAfter(cursor)) {
                    int gap = (int) Duration.between(cursor, interval[0]).toMinutes();
                    if (gap >= 20) {
                        freeSlots.add(new DailyBriefSnapshotDto.FreeTimeSlot(
                                cursor.format(TIME_FORMATTER),
                                interval[0].format(TIME_FORMATTER),
                                gap));
                        remainingAvailableMinutes += gap;
                    }
                }
                if (interval[1].isAfter(cursor)) {
                    cursor = interval[1];
                }
            }
            if (cursor.isBefore(WORKDAY_END)) {
                int gap = (int) Duration.between(cursor, WORKDAY_END).toMinutes();
                if (gap >= 20) {
                    freeSlots.add(new DailyBriefSnapshotDto.FreeTimeSlot(
                            cursor.format(TIME_FORMATTER),
                            WORKDAY_END.format(TIME_FORMATTER),
                            gap));
                    remainingAvailableMinutes += gap;
                }
            }
        }

        boolean isOverloaded = workloadMinutes > remainingAvailableMinutes || remainingAvailableMinutes < 60;
        return new DailyBriefSnapshotDto.CapacitySnapshot(
                workdayMinutes,
                scheduledMinutes,
                remainingAvailableMinutes,
                workloadMinutes,
                isOverloaded,
                freeSlots);
    }

    private LocalTime roundUpToNextQuarterHour(LocalTime t) {
        int minute = t.getMinute();
        int mod = minute % 15;
        LocalTime base = LocalTime.of(t.getHour(), minute);
        if (mod == 0)
            return base;
        int add = 15 - mod;
        LocalTime rounded = base.plusMinutes(add);
        return rounded.isBefore(base) ? LocalTime.of(23, 59) : rounded;
    }

    private DailyBriefSnapshotDto.CalendarModule buildCalendarModule(
            HomeDashboardResponse dashboard, LocalDate date, Instant nowInstant, ZoneId zoneId) {
        try {
            if (dashboard.schedule() == null) {
                return new DailyBriefSnapshotDto.CalendarModule("UNAVAILABLE", Collections.emptyList(),
                        Collections.emptyList());
            }

            Set<UUID> conflictingEventIds = new HashSet<>();
            if (dashboard.schedule().conflicts() != null) {
                for (ScheduleConflictDto conflict : dashboard.schedule().conflicts()) {
                    if (conflict.eventId1() != null)
                        conflictingEventIds.add(conflict.eventId1());
                    if (conflict.eventId2() != null)
                        conflictingEventIds.add(conflict.eventId2());
                }
            }

            // Map incomplete prep items by eventId so they aren't dropped
            Map<UUID, List<String>> prepByEventId = new HashMap<>();
            if (dashboard.schedule().incompletePrepItems() != null) {
                for (EventPrepItemDto prep : dashboard.schedule().incompletePrepItems()) {
                    if (prep.eventId() != null && prep.text() != null && !prep.text().isBlank()) {
                        prepByEventId.computeIfAbsent(prep.eventId(), k -> new ArrayList<>())
                                .add(truncateText(prep.text(), 80));
                    }
                }
            }

            List<DailyBriefSnapshotDto.EventBriefItem> events = new ArrayList<>();
            if (dashboard.schedule().eventsToday() != null) {
                for (EventSummaryDto e : dashboard.schedule().eventsToday()) {
                    String startTimeStr = e.startAt() != null ? e.startAt().atZone(zoneId).format(TIME_FORMATTER) : "";
                    String endTimeStr = e.endAt() != null ? e.endAt().atZone(zoneId).format(TIME_FORMATTER) : "";
                    boolean hasConflict = e.id() != null && conflictingEventIds.contains(e.id());
                    boolean isPast = !e.allDay() && e.endAt() != null && e.endAt().isBefore(nowInstant);

                    List<String> prepParts = new ArrayList<>();
                    if (e.prepTitle() != null && !e.prepTitle().isBlank()) {
                        prepParts.add(e.prepTitle().trim());
                    }
                    if (e.id() != null && prepByEventId.containsKey(e.id())) {
                        prepParts.addAll(prepByEventId.get(e.id()));
                    }
                    String prepNotes = prepParts.isEmpty()
                            ? (e.requiresPrep() ? "Preparation required" : null)
                            : truncateText(String.join("; ", prepParts), 180);

                    events.add(new DailyBriefSnapshotDto.EventBriefItem(
                            e.id() != null ? e.id().toString() : UUID.randomUUID().toString(),
                            truncateText(e.title(), 120),
                            startTimeStr,
                            endTimeStr,
                            e.allDay(),
                            nullIfBlank(truncateText(e.location(), 80)),
                            hasConflict,
                            prepNotes,
                            isPast));
                    if (events.size() >= 12)
                        break;
                }
            }

            List<DailyBriefSnapshotDto.CalendarCommitmentBriefItem> commitments = new ArrayList<>();
            if (dashboard.schedule().remindersToday() != null) {
                for (var r : dashboard.schedule().remindersToday()) {
                    String remindDate = r.getRemindAt() != null
                            ? r.getRemindAt().atZone(zoneId).toLocalDate().toString()
                            : date.toString();
                    String remindTime = r.getRemindAt() != null ? r.getRemindAt().atZone(zoneId).format(TIME_FORMATTER)
                            : null;
                    commitments.add(new DailyBriefSnapshotDto.CalendarCommitmentBriefItem(
                            r.getId() != null ? r.getId().toString() : UUID.randomUUID().toString(),
                            truncateText(r.getTitle(), 100),
                            remindDate,
                            remindTime,
                            "REMINDER"));
                    if (commitments.size() >= 5)
                        break;
                }
            }

            return new DailyBriefSnapshotDto.CalendarModule("AVAILABLE", events, commitments);
        } catch (Exception e) {
            log.warn("Failed to assemble Calendar module for brief snapshot: {}", e.getMessage());
            return new DailyBriefSnapshotDto.CalendarModule("UNAVAILABLE", Collections.emptyList(),
                    Collections.emptyList());
        }
    }

    private DailyBriefSnapshotDto.ProjectsModule buildProjectsModule(HomeDashboardResponse dashboard, ZoneId zoneId) {
        try {
            if (dashboard.projects() == null) {
                return new DailyBriefSnapshotDto.ProjectsModule("UNAVAILABLE", 0, 0, 0, 0,
                        Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
            }

            List<DailyBriefSnapshotDto.ActiveProjectBriefItem> activeProjects = new ArrayList<>();
            if (dashboard.projects().activeProjects() != null) {
                for (ProjectProgressSummaryDto p : dashboard.projects().activeProjects()) {
                    double progress = p.progressPercent() != null ? p.progressPercent().doubleValue() : 0.0;
                    activeProjects.add(new DailyBriefSnapshotDto.ActiveProjectBriefItem(
                            p.id() != null ? p.id().toString() : UUID.randomUUID().toString(),
                            truncateText(p.name(), 100),
                            p.status(),
                            p.priority(),
                            progress,
                            nullIfBlank(p.category())));
                    if (activeProjects.size() >= 5)
                        break;
                }
            }

            List<DailyBriefSnapshotDto.UpcomingMilestoneBriefItem> milestones = new ArrayList<>();
            if (dashboard.projects().upcomingMilestones() != null) {
                for (MilestoneSummaryDto m : dashboard.projects().upcomingMilestones()) {
                    LocalDate dueDate = m.dueAt() != null ? m.dueAt().atZone(zoneId).toLocalDate() : null;
                    milestones.add(new DailyBriefSnapshotDto.UpcomingMilestoneBriefItem(
                            m.id() != null ? m.id().toString() : UUID.randomUUID().toString(),
                            m.projectId() != null ? m.projectId().toString() : null,
                            truncateText(m.projectName(), 80),
                            truncateText(m.name(), 100),
                            dueDate,
                            m.status()));
                    if (milestones.size() >= 5)
                        break;
                }
            }

            List<DailyBriefSnapshotDto.BlockedBriefItem> blockedItems = new ArrayList<>();
            int totalBlocked = 0;
            if (taskRepository != null) {
                try {
                    List<Task> blockedTasks = taskRepository.findByStatus("BLOCKED").stream()
                            .filter(t -> !t.isFrozen())
                            .toList();
                    totalBlocked = blockedTasks.size();
                    for (Task t : blockedTasks) {
                        blockedItems.add(new DailyBriefSnapshotDto.BlockedBriefItem(
                                t.getId() != null ? t.getId().toString() : UUID.randomUUID().toString(),
                                "TASK",
                                truncateText(t.getTitle(), 100),
                                t.getProjectId() != null ? t.getProjectId().toString() : "Direct Task",
                                nullIfBlank(truncateText(t.getDescription(), 140))));
                        if (blockedItems.size() >= 5)
                            break;
                    }
                } catch (Exception ex) {
                    log.debug("No blocked tasks retrieved: {}", ex.getMessage());
                }
            }

            Integer deepWorkMin = dashboard.projects().recentDeepWork() != null
                    ? dashboard.projects().recentDeepWork().totalMinutesLast7Days()
                    : 0;
            Integer deepWorkSessions = dashboard.projects().recentDeepWork() != null
                    ? dashboard.projects().recentDeepWork().sessionsCountLast7Days()
                    : 0;

            return new DailyBriefSnapshotDto.ProjectsModule(
                    "AVAILABLE",
                    dashboard.projects().activeProjectCount(),
                    totalBlocked,
                    deepWorkMin,
                    deepWorkSessions,
                    activeProjects,
                    milestones,
                    blockedItems);
        } catch (Exception e) {
            log.warn("Failed to assemble Projects module for brief snapshot: {}", e.getMessage());
            return new DailyBriefSnapshotDto.ProjectsModule("UNAVAILABLE", 0, 0, 0, 0,
                    Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        }
    }

    private DailyBriefSnapshotDto.TasksModule buildTasksModule(HomeDashboardResponse dashboard, LocalDate today,
            ZoneId zoneId) {
        try {
            if (dashboard.tasks() == null) {
                return new DailyBriefSnapshotDto.TasksModule("UNAVAILABLE", 0, 0, 0, 0, 0,
                        Collections.emptyList(), Collections.emptyList(), Collections.emptyList(),
                        Collections.emptyList());
            }

            Set<String> includedIds = new HashSet<>();
            Set<String> seenTitleProjectKeys = new HashSet<>();

            List<DailyBriefSnapshotDto.TaskBriefItem> overdue = new ArrayList<>();
            if (dashboard.tasks().overdueTasks() != null) {
                for (TaskSummaryDto t : dashboard.tasks().overdueTasks()) {
                    String dedupKey = taskDedupKey(t);
                    if (!seenTitleProjectKeys.add(dedupKey))
                        continue;
                    LocalDate dueDate = t.dueAt() != null ? t.dueAt().atZone(zoneId).toLocalDate() : null;
                    long daysOverdue = dueDate != null ? Math.max(1, ChronoUnit.DAYS.between(dueDate, today)) : 1;
                    String id = t.id() != null ? t.id().toString() : UUID.randomUUID().toString();
                    includedIds.add(id);
                    overdue.add(toTaskBriefItem(id, t, dueDate, daysOverdue));
                    if (overdue.size() >= 8)
                        break;
                }
            }

            List<DailyBriefSnapshotDto.TaskBriefItem> dueToday = new ArrayList<>();
            if (dashboard.tasks().dueTodayTasks() != null) {
                for (TaskSummaryDto t : dashboard.tasks().dueTodayTasks()) {
                    String dedupKey = taskDedupKey(t);
                    if (!seenTitleProjectKeys.add(dedupKey))
                        continue;
                    LocalDate dueDate = t.dueAt() != null ? t.dueAt().atZone(zoneId).toLocalDate() : today;
                    String id = t.id() != null ? t.id().toString() : UUID.randomUUID().toString();
                    includedIds.add(id);
                    dueToday.add(toTaskBriefItem(id, t, dueDate, 0L));
                    if (dueToday.size() >= 8)
                        break;
                }
            }

            List<DailyBriefSnapshotDto.TaskBriefItem> inProgress = new ArrayList<>();
            if (dashboard.tasks().inProgressTasks() != null) {
                for (TaskSummaryDto t : dashboard.tasks().inProgressTasks()) {
                    String id = t.id() != null ? t.id().toString() : UUID.randomUUID().toString();
                    if (!includedIds.contains(id) && seenTitleProjectKeys.add(taskDedupKey(t))) {
                        includedIds.add(id);
                        LocalDate dueDate = t.dueAt() != null ? t.dueAt().atZone(zoneId).toLocalDate() : null;
                        inProgress.add(toTaskBriefItem(id, t, dueDate, 0L));
                        if (inProgress.size() >= 5)
                            break;
                    }
                }
            }

            List<DailyBriefSnapshotDto.TaskBriefItem> upcoming = new ArrayList<>();
            if (dashboard.tasks().highPriorityTasks() != null) {
                for (TaskSummaryDto t : dashboard.tasks().highPriorityTasks()) {
                    String id = t.id() != null ? t.id().toString() : UUID.randomUUID().toString();
                    if (!includedIds.contains(id) && seenTitleProjectKeys.add(taskDedupKey(t))) {
                        LocalDate dueDate = t.dueAt() != null ? t.dueAt().atZone(zoneId).toLocalDate() : null;
                        upcoming.add(toTaskBriefItem(id, t, dueDate, 0L));
                        if (upcoming.size() >= 5)
                            break;
                    }
                }
            }

            return new DailyBriefSnapshotDto.TasksModule(
                    "AVAILABLE",
                    dashboard.tasks().overdueCount(),
                    dashboard.tasks().dueTodayCount(),
                    dashboard.tasks().inProgressCount(),
                    dashboard.tasks().highPriorityCount(),
                    dashboard.tasks().totalEstimatedMinutes(),
                    overdue,
                    dueToday,
                    inProgress,
                    upcoming);
        } catch (Exception e) {
            log.warn("Failed to assemble Tasks module for brief snapshot: {}", e.getMessage());
            return new DailyBriefSnapshotDto.TasksModule("UNAVAILABLE", 0, 0, 0, 0, 0,
                    Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        }
    }

    private String taskDedupKey(TaskSummaryDto t) {
        String title = t.title() != null ? t.title().trim().toLowerCase() : "";
        String project = t.projectName() != null ? t.projectName().trim().toLowerCase() : "";
        return title + "|" + project;
    }

    private DailyBriefSnapshotDto.TaskBriefItem toTaskBriefItem(
            String id, TaskSummaryDto t, LocalDate dueDate, long daysOverdue) {
        return new DailyBriefSnapshotDto.TaskBriefItem(
                id,
                truncateText(t.title(), 100),
                nullIfBlank(truncateText(t.projectName(), 80)),
                dueDate,
                t.priority(),
                t.estimatedMinutes(),
                daysOverdue > 0 ? daysOverdue : null,
                t.status(),
                nullIfBlank(truncateText(t.description(), 120)),
                nullIfBlank(truncateText(t.milestoneName(), 60)),
                t.isRecurring() ? Boolean.TRUE : null);
    }

    private DailyBriefSnapshotDto.FinancesModule buildFinancesModule(HomeDashboardResponse dashboard, LocalDate date) {
        try {
            if (dashboard.finances() == null && dashboard.budget() == null) {
                return new DailyBriefSnapshotDto.FinancesModule("UNAVAILABLE", "INR", 0, 0, 0,
                        Collections.emptyMap(), Collections.emptyList(), Collections.emptyList(),
                        Collections.emptyList(), Collections.emptyList());
            }

            Map<String, Object> metrics = new LinkedHashMap<>();
            if (dashboard.finances() != null) {
                metrics.put("totalDueSoonAmount",
                        dashboard.finances().totalDueSoonAmount() != null ? dashboard.finances().totalDueSoonAmount()
                                : BigDecimal.ZERO);
                if (dashboard.finances().overallCreditUtilization() != null) {
                    metrics.put("creditUtilizationPercent",
                            dashboard.finances().overallCreditUtilization().overallUtilizationPercent());
                }
                metrics.put("activeCreditCardCount",
                        dashboard.finances().creditCards() != null ? dashboard.finances().creditCards().size() : 0);
            }
            if (dashboard.budget() != null) {
                metrics.put("totalBudgeted",
                        dashboard.budget().totalBudgeted() != null ? dashboard.budget().totalBudgeted()
                                : BigDecimal.ZERO);
                metrics.put("totalSpent",
                        dashboard.budget().totalSpent() != null ? dashboard.budget().totalSpent() : BigDecimal.ZERO);
                metrics.put("remainingBudget",
                        dashboard.budget().remainingBudget() != null ? dashboard.budget().remainingBudget()
                                : BigDecimal.ZERO);
                metrics.put("consumptionPercent",
                        dashboard.budget().consumptionPercent() != null ? dashboard.budget().consumptionPercent()
                                : 0.0);
            }

            int overdueCount = 0;
            int dueTodayCount = 0;
            int dueSoonCount = 0;
            List<DailyBriefSnapshotDto.FinancialObligationBriefItem> obligations = new ArrayList<>();
            if (dashboard.finances() != null) {
                if (dashboard.finances().overdue() != null) {
                    overdueCount = dashboard.finances().overdue().size();
                    for (CommitmentSummaryDto c : dashboard.finances().overdue()) {
                        obligations.add(new DailyBriefSnapshotDto.FinancialObligationBriefItem(
                                c.id() != null ? c.id().toString() : UUID.randomUUID().toString(),
                                truncateText(c.name(), 100),
                                c.amount() != null ? c.amount().toPlainString() : "0.00",
                                c.dueDate(),
                                true,
                                c.accountName() != null ? c.accountName() : "Commitment",
                                "OVERDUE"));
                        if (obligations.size() >= 10)
                            break;
                    }
                }
                if (dashboard.finances().dueToday() != null) {
                    dueTodayCount = dashboard.finances().dueToday().size();
                    for (CommitmentSummaryDto c : dashboard.finances().dueToday()) {
                        if (obligations.size() >= 10)
                            break;
                        obligations.add(new DailyBriefSnapshotDto.FinancialObligationBriefItem(
                                c.id() != null ? c.id().toString() : UUID.randomUUID().toString(),
                                truncateText(c.name(), 100),
                                c.amount() != null ? c.amount().toPlainString() : "0.00",
                                c.dueDate(),
                                false,
                                c.accountName() != null ? c.accountName() : "Commitment",
                                "URGENT"));
                    }
                }
                if (dashboard.finances().dueSoon() != null) {
                    dueSoonCount = dashboard.finances().dueSoon().size();
                    for (CommitmentSummaryDto c : dashboard.finances().dueSoon()) {
                        if (obligations.size() >= 10)
                            break;
                        obligations.add(new DailyBriefSnapshotDto.FinancialObligationBriefItem(
                                c.id() != null ? c.id().toString() : UUID.randomUUID().toString(),
                                truncateText(c.name(), 100),
                                c.amount() != null ? c.amount().toPlainString() : "0.00",
                                c.dueDate(),
                                false,
                                c.accountName() != null ? c.accountName() : "Commitment",
                                c.isUrgent() ? "URGENT" : "HIGH"));
                    }
                }
            }

            List<DailyBriefSnapshotDto.BudgetAlertBriefItem> budgetAlerts = new ArrayList<>();
            if (dashboard.budget() != null && dashboard.budget().categories() != null) {
                for (CategorySpendingSummaryDto cs : dashboard.budget().categories()) {
                    if (cs.isOverLimit() || cs.isApproachingLimit()
                            || (cs.consumptionPercent() != null && cs.consumptionPercent() >= 80.0)) {
                        budgetAlerts.add(new DailyBriefSnapshotDto.BudgetAlertBriefItem(
                                cs.categoryName(),
                                cs.spentAmount() != null ? cs.spentAmount().toPlainString() : "0.00",
                                cs.budgetedAmount() != null ? cs.budgetedAmount().toPlainString() : "0.00",
                                cs.consumptionPercent() != null ? cs.consumptionPercent() : 0.0,
                                String.format("%s budget at %.1f%% utilization", cs.categoryName(),
                                        cs.consumptionPercent() != null ? cs.consumptionPercent() : 0.0)));
                    }
                }
            }

            // Pruned credit card alerts: only cards with balance > 0 and (high util >= 50%,
            // due within [-7, +10] days, or manual pay with minDue > 0)
            List<DailyBriefSnapshotDto.CreditCardAlertBriefItem> creditCardAlerts = new ArrayList<>();
            if (dashboard.finances() != null && dashboard.finances().creditCards() != null) {
                for (CreditCardSummaryDto card : dashboard.finances().creditCards()) {
                    BigDecimal bal = card.currentBalance() != null ? card.currentBalance() : BigDecimal.ZERO;
                    if (bal.compareTo(BigDecimal.ZERO) <= 0)
                        continue;
                    BigDecimal minDue = card.minAmountDue() != null ? card.minAmountDue() : BigDecimal.ZERO;
                    boolean highUtil = card.utilizationPercent() != null && card.utilizationPercent() >= 50.0;
                    long daysToDue = card.paymentDueDate() != null
                            ? ChronoUnit.DAYS.between(date, card.paymentDueDate())
                            : 999L;
                    boolean dueSoon = daysToDue >= -7 && daysToDue <= 10;
                    boolean manualWithMinDue = !card.autoPayEnabled() && minDue.compareTo(BigDecimal.ZERO) > 0;
                    if (highUtil || dueSoon || manualWithMinDue) {
                        creditCardAlerts.add(new DailyBriefSnapshotDto.CreditCardAlertBriefItem(
                                card.id() != null ? card.id().toString() : UUID.randomUUID().toString(),
                                truncateText(card.cardName(), 60),
                                bal.toPlainString(),
                                card.minAmountDue() != null ? card.minAmountDue().toPlainString() : null,
                                card.paymentDueDate(),
                                card.utilizationPercent(),
                                card.autoPayEnabled()));
                    }
                }
            }

            // Upcoming SIPs due in the next 7 days
            List<DailyBriefSnapshotDto.SipBriefItem> upcomingSips = new ArrayList<>();
            if (dashboard.finances() != null && dashboard.finances().upcomingSips() != null) {
                int todayDom = date.getDayOfMonth();
                for (InvestmentSipSummaryDto sip : dashboard.finances().upcomingSips()) {
                    if (sip.sipDay() != null) {
                        int diff = sip.sipDay() - todayDom;
                        if (diff >= 0 && diff <= 7) {
                            upcomingSips.add(new DailyBriefSnapshotDto.SipBriefItem(
                                    sip.id() != null ? sip.id().toString() : UUID.randomUUID().toString(),
                                    truncateText(sip.name(), 60),
                                    sip.sipAmount() != null ? sip.sipAmount().toPlainString() : "0.00",
                                    sip.sipDay()));
                        }
                    }
                }
            }

            return new DailyBriefSnapshotDto.FinancesModule(
                    "AVAILABLE",
                    "INR",
                    overdueCount,
                    dueTodayCount,
                    dueSoonCount,
                    metrics,
                    obligations,
                    budgetAlerts,
                    creditCardAlerts.isEmpty() ? null : creditCardAlerts,
                    upcomingSips.isEmpty() ? null : upcomingSips);
        } catch (Exception e) {
            log.warn("Failed to assemble Finances module for brief snapshot: {}", e.getMessage());
            return new DailyBriefSnapshotDto.FinancesModule("UNAVAILABLE", "INR", 0, 0, 0,
                    Collections.emptyMap(), Collections.emptyList(), Collections.emptyList(),
                    Collections.emptyList(), Collections.emptyList());
        }
    }

    private DailyBriefSnapshotDto.VehiclesModule buildVehiclesModule(HomeDashboardResponse dashboard) {
        try {
            if (dashboard.vehicles() == null) {
                return new DailyBriefSnapshotDto.VehiclesModule("UNAVAILABLE", null,
                        Collections.emptyList(), Collections.emptyList(), Collections.emptyList(),
                        Collections.emptyList());
            }

            VehicleAgendaSummaryDto veh = dashboard.vehicles();
            List<DailyBriefSnapshotDto.VehicleMaintenanceBriefItem> maintenance = new ArrayList<>();
            if (veh.upcomingMaintenance() != null) {
                for (VehicleAgendaSummaryDto.VehicleMaintenanceItemDto m : veh.upcomingMaintenance()) {
                    maintenance.add(new DailyBriefSnapshotDto.VehicleMaintenanceBriefItem(
                            m.id() != null ? m.id().toString() : UUID.randomUUID().toString(),
                            truncateText(m.vehicleName(), 60),
                            truncateText(m.itemName(), 80),
                            m.nextDueAt(),
                            m.nextDueKm(),
                            m.isOverdue()));
                    if (maintenance.size() >= 5)
                        break;
                }
            }

            List<DailyBriefSnapshotDto.VehicleDocExpiryBriefItem> docs = new ArrayList<>();
            if (veh.expiringDocuments() != null) {
                for (VehicleAgendaSummaryDto.VehicleDocExpiryDto d : veh.expiringDocuments()) {
                    docs.add(new DailyBriefSnapshotDto.VehicleDocExpiryBriefItem(
                            d.id() != null ? d.id().toString() : UUID.randomUUID().toString(),
                            truncateText(d.vehicleName(), 60),
                            d.docType(),
                            truncateText(d.title(), 80),
                            d.expiryDate(),
                            d.daysRemaining(),
                            d.isExpired()));
                    if (docs.size() >= 5)
                        break;
                }
            }

            List<DailyBriefSnapshotDto.VehicleObligationBriefItem> obligations = new ArrayList<>();
            if (veh.upcomingObligations() != null) {
                for (VehicleAgendaSummaryDto.VehicleObligationSummaryDto o : veh.upcomingObligations()) {
                    obligations.add(new DailyBriefSnapshotDto.VehicleObligationBriefItem(
                            o.id() != null ? o.id().toString() : UUID.randomUUID().toString(),
                            truncateText(o.vehicleName(), 60),
                            truncateText(o.obligationType(), 80),
                            o.amount() != null ? o.amount().toPlainString() : "0.00",
                            o.dueDate()));
                    if (obligations.size() >= 5)
                        break;
                }
            }

            List<DailyBriefSnapshotDto.VehicleTaskBriefItem> pendingTasks = new ArrayList<>();
            if (veh.pendingTasks() != null) {
                for (VehicleAgendaSummaryDto.VehicleTaskSummaryDto vt : veh.pendingTasks()) {
                    pendingTasks.add(new DailyBriefSnapshotDto.VehicleTaskBriefItem(
                            vt.id() != null ? vt.id().toString() : UUID.randomUUID().toString(),
                            truncateText(vt.vehicleName(), 60),
                            truncateText(vt.title(), 80),
                            vt.priority()));
                    if (pendingTasks.size() >= 5)
                        break;
                }
            }

            return new DailyBriefSnapshotDto.VehiclesModule(
                    "AVAILABLE",
                    veh.primaryVehicleKm(),
                    maintenance,
                    docs,
                    obligations,
                    pendingTasks.isEmpty() ? null : pendingTasks);
        } catch (Exception e) {
            log.warn("Failed to assemble Vehicles module for brief snapshot: {}", e.getMessage());
            return new DailyBriefSnapshotDto.VehiclesModule("UNAVAILABLE", null,
                    Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        }
    }

    private DailyBriefSnapshotDto.IntelligenceModule buildIntelligenceModule(HomeDashboardResponse dashboard) {
        try {
            if (dashboard.intelligence() == null) {
                return new DailyBriefSnapshotDto.IntelligenceModule("UNAVAILABLE", Collections.emptyList());
            }

            List<IntelligenceAgendaSummaryDto.IntelligenceArticleSummaryDto> candidates = dashboard.intelligence()
                    .topDailyArticles() != null
                            ? dashboard.intelligence().topDailyArticles()
                            : Collections.emptyList();

            // Prefer unread articles; fall back to all if all are already read
            List<IntelligenceAgendaSummaryDto.IntelligenceArticleSummaryDto> unread = candidates.stream()
                    .filter(a -> !a.isRead())
                    .toList();
            List<IntelligenceAgendaSummaryDto.IntelligenceArticleSummaryDto> selected = unread.isEmpty() ? candidates
                    : unread;

            List<DailyBriefSnapshotDto.IntelligenceArticleBriefItem> articles = new ArrayList<>();
            for (IntelligenceAgendaSummaryDto.IntelligenceArticleSummaryDto a : selected) {
                String sourceUrl = "https://monday.app/intelligence";
                if (articleRepository != null && a.id() != null) {
                    try {
                        Optional<Article> artOpt = articleRepository.findById(a.id());
                        if (artOpt.isPresent()) {
                            Article art = artOpt.get();
                            if (art.getCanonicalUrl() != null && !art.getCanonicalUrl().isBlank()) {
                                sourceUrl = art.getCanonicalUrl();
                            } else if (art.getOriginalUrl() != null && !art.getOriginalUrl().isBlank()) {
                                sourceUrl = art.getOriginalUrl();
                            }
                        }
                    } catch (Exception ex) {
                        log.debug("Could not resolve article URL: {}", ex.getMessage());
                    }
                }

                articles.add(new DailyBriefSnapshotDto.IntelligenceArticleBriefItem(
                        a.id() != null ? a.id().toString() : UUID.randomUUID().toString(),
                        truncateText(a.title(), 120),
                        truncateText(a.sourceName(), 60),
                        sourceUrl,
                        a.areaOfInterest(),
                        a.publishedAt() != null ? a.publishedAt().toInstant() : Instant.now(),
                        truncateText(a.summarySnippet(), 280)));
                if (articles.size() >= 4)
                    break;
            }

            return new DailyBriefSnapshotDto.IntelligenceModule("AVAILABLE", articles);
        } catch (Exception e) {
            log.warn("Failed to assemble Intelligence module for brief snapshot: {}", e.getMessage());
            return new DailyBriefSnapshotDto.IntelligenceModule("UNAVAILABLE", Collections.emptyList());
        }
    }

    private DailyBriefSnapshotDto.AdministrationModule buildAdministrationModule(HomeDashboardResponse dashboard,
            LocalDate briefDate) {
        try {
            if (dashboard.administration() == null && importantDateService == null) {
                return new DailyBriefSnapshotDto.AdministrationModule(
                        "UNAVAILABLE", 0, Collections.emptyList(), Collections.emptyList(),
                        Collections.emptyList(), Collections.emptyList());
            }

            List<DailyBriefSnapshotDto.OccasionBriefItem> occasionsToday = new ArrayList<>();
            List<DailyBriefSnapshotDto.OccasionBriefItem> upcomingOccasions = new ArrayList<>();

            if (importantDateService != null) {
                for (ImportantDateDto occ : importantDateService.getOccasionsForDate(briefDate)) {
                    occasionsToday.add(new DailyBriefSnapshotDto.OccasionBriefItem(
                            occ.id() != null ? occ.id().toString() : UUID.randomUUID().toString(),
                            truncateText(occ.title(), 120),
                            occ.dateType(),
                            nullIfBlank(truncateText(occ.personName(), 80)),
                            occ.date(),
                            occ.daysRemaining()));
                }
                for (ImportantDateDto occ : importantDateService.getUpcomingOccasionsForDate(briefDate, 30)) {
                    upcomingOccasions.add(new DailyBriefSnapshotDto.OccasionBriefItem(
                            occ.id() != null ? occ.id().toString() : UUID.randomUUID().toString(),
                            truncateText(occ.title(), 120),
                            occ.dateType(),
                            nullIfBlank(truncateText(occ.personName(), 80)),
                            occ.date(),
                            occ.daysRemaining()));
                    if (upcomingOccasions.size() >= 10)
                        break;
                }
            } else if (dashboard.administration() != null) {
                if (dashboard.administration().occasionsToday() != null) {
                    for (var occ : dashboard.administration().occasionsToday()) {
                        occasionsToday.add(new DailyBriefSnapshotDto.OccasionBriefItem(
                                occ.id() != null ? occ.id().toString() : UUID.randomUUID().toString(),
                                truncateText(occ.title(), 120),
                                occ.dateType(),
                                nullIfBlank(truncateText(occ.personName(), 80)),
                                occ.date(),
                                occ.daysRemaining()));
                    }
                }
                if (dashboard.administration().upcomingDates() != null) {
                    for (var occ : dashboard.administration().upcomingDates()) {
                        if (occ.daysRemaining() <= 30) {
                            upcomingOccasions.add(new DailyBriefSnapshotDto.OccasionBriefItem(
                                    occ.id() != null ? occ.id().toString() : UUID.randomUUID().toString(),
                                    truncateText(occ.title(), 120),
                                    occ.dateType(),
                                    nullIfBlank(truncateText(occ.personName(), 80)),
                                    occ.date(),
                                    occ.daysRemaining()));
                        }
                        if (upcomingOccasions.size() >= 10)
                            break;
                    }
                }
            }

            List<DailyBriefSnapshotDto.AdminObligationBriefItem> upcomingObligations = new ArrayList<>();
            List<DailyBriefSnapshotDto.AdminAppointmentBriefItem> upcomingAppointments = new ArrayList<>();
            Integer pendingChecklistCount = null;

            if (dashboard.administration() != null) {
                pendingChecklistCount = dashboard.administration().pendingChecklistItemsCount();
                if (dashboard.administration().upcomingObligations() != null) {
                    for (var ob : dashboard.administration().upcomingObligations()) {
                        String amt = ob.expectedAmount() != null
                                ? (ob.currency() != null ? ob.currency() + " " : "")
                                        + ob.expectedAmount().toPlainString()
                                : null;
                        upcomingObligations.add(new DailyBriefSnapshotDto.AdminObligationBriefItem(
                                ob.id() != null ? ob.id().toString() : UUID.randomUUID().toString(),
                                truncateText(ob.name(), 120),
                                ob.obligationType(),
                                ob.category(),
                                ob.nextDueDate(),
                                ob.isOverdue(),
                                amt));
                        if (upcomingObligations.size() >= 8)
                            break;
                    }
                }
                if (dashboard.administration().upcomingAppointments() != null) {
                    for (var ap : dashboard.administration().upcomingAppointments()) {
                        upcomingAppointments.add(new DailyBriefSnapshotDto.AdminAppointmentBriefItem(
                                ap.id() != null ? ap.id().toString() : UUID.randomUUID().toString(),
                                truncateText(ap.title(), 100),
                                ap.startAt(),
                                nullIfBlank(truncateText(ap.location(), 80))));
                        if (upcomingAppointments.size() >= 5)
                            break;
                    }
                }
            }

            return new DailyBriefSnapshotDto.AdministrationModule(
                    "AVAILABLE",
                    pendingChecklistCount,
                    occasionsToday,
                    upcomingOccasions,
                    upcomingObligations,
                    upcomingAppointments.isEmpty() ? null : upcomingAppointments);
        } catch (Exception e) {
            log.warn("Failed to assemble Administration module for brief snapshot: {}", e.getMessage());
            return new DailyBriefSnapshotDto.AdministrationModule(
                    "UNAVAILABLE", 0, Collections.emptyList(), Collections.emptyList(),
                    Collections.emptyList(), Collections.emptyList());
        }
    }

    private DailyBriefSnapshotDto.CareerModule buildCareerModule(HomeDashboardResponse dashboard) {
        try {
            if (dashboard.career() == null || !dashboard.career().hasActivePlan()) {
                return null; // Pruned when no active career plan exists
            }
            CareerAgendaSummaryDto car = dashboard.career();
            List<DailyBriefSnapshotDto.CareerMilestoneBriefItem> milestones = new ArrayList<>();
            if (car.activeMilestones() != null) {
                for (var m : car.activeMilestones()) {
                    milestones.add(new DailyBriefSnapshotDto.CareerMilestoneBriefItem(
                            m.id(),
                            truncateText(m.name(), 100),
                            m.dueDate(),
                            m.priority(),
                            m.progressPercent()));
                    if (milestones.size() >= 3)
                        break;
                }
            }

            List<DailyBriefSnapshotDto.CareerTaskBriefItem> tasks = new ArrayList<>();
            if (car.upcomingCareerTasks() != null) {
                for (var t : car.upcomingCareerTasks()) {
                    tasks.add(new DailyBriefSnapshotDto.CareerTaskBriefItem(
                            t.id(),
                            truncateText(t.title(), 100),
                            truncateText(t.milestoneName(), 80),
                            t.priority(),
                            t.dueDate()));
                    if (tasks.size() >= 5)
                        break;
                }
            }

            return new DailyBriefSnapshotDto.CareerModule(
                    "AVAILABLE",
                    truncateText(car.planName(), 100),
                    car.targetDate(),
                    car.daysToTarget(),
                    car.progressPercent(),
                    milestones,
                    tasks);
        } catch (Exception e) {
            log.warn("Failed to assemble Career module for brief snapshot: {}", e.getMessage());
            return null;
        }
    }

    private String truncateText(String text, int maxLength) {
        if (text == null)
            return "";
        String trimmed = text.trim();
        if (trimmed.length() <= maxLength)
            return trimmed;
        return trimmed.substring(0, maxLength - 3) + "...";
    }

    private String nullIfBlank(String text) {
        return (text == null || text.isBlank()) ? null : text;
    }
}
