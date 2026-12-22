package com.monday.app.core.service;

import com.monday.app.agenda.dto.*;
import com.monday.app.agenda.service.HomeDashboardService;
import com.monday.app.core.dto.OperationalSignalDto;
import com.monday.app.core.dto.OperationalSignalsCountResponse;
import com.monday.app.core.dto.OperationalSignalsResponse;
import com.monday.app.event.service.EventService;
import com.monday.app.reminder.entity.Reminder;
import com.monday.app.reminder.repository.ReminderRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class OperationalSignalsService {

    private final HomeDashboardService homeDashboardService;
    private final ReminderRepository reminderRepository;
    private final EventService eventService;

    public OperationalSignalsService(
            HomeDashboardService homeDashboardService,
            ReminderRepository reminderRepository,
            EventService eventService) {
        this.homeDashboardService = homeDashboardService;
        this.reminderRepository = reminderRepository;
        this.eventService = eventService;
    }

    public OperationalSignalsCountResponse getSignalCounts(ZoneId zoneId) {
        OperationalSignalsResponse full = getSignals(zoneId);
        return new OperationalSignalsCountResponse(full.totalCount(), full.criticalCount());
    }

    public OperationalSignalsResponse getSignals(ZoneId zoneId) {
        ZoneId resolvedZone = zoneId != null ? zoneId : ZoneId.systemDefault();
        LocalDate today = LocalDate.now(resolvedZone);
        HomeDashboardResponse dashboard = homeDashboardService.getDashboard(today, resolvedZone);

        List<OperationalSignalDto> signals = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        // 1. Urgent / Overdue / Due <= 48h Tasks (excludes far-future > 48h and completed)
        if (dashboard.tasks() != null) {
            Instant horizon48h = Instant.now().plus(48, ChronoUnit.HOURS);
            addTaskSignals(signals, seenIds, dashboard.tasks().overdueTasks(), "CRITICAL", "Overdue");
            addTaskSignals(signals, seenIds, dashboard.tasks().dueTodayTasks(), "URGENT", "Due Today");
            if (dashboard.tasks().highPriorityTasks() != null) {
                for (TaskSummaryDto t : dashboard.tasks().highPriorityTasks()) {
                    if (t.dueAt() != null && !t.dueAt().isAfter(horizon48h)) {
                        addSingleTaskSignal(signals, seenIds, t, "URGENT", "Due Soon");
                    }
                }
            }
        }

        // 2. Active Reminders (excludes DISMISSED / COMPLETED)
        List<Reminder> reminders = reminderRepository.findAll();
        for (Reminder r : reminders) {
            if ("DISMISSED".equalsIgnoreCase(r.getStatus()) || "COMPLETED".equalsIgnoreCase(r.getStatus())) {
                continue;
            }
            String dueLabel = r.getRemindAt() != null
                    ? r.getRemindAt().atZone(resolvedZone).toLocalDate().toString()
                    : "Pending";
            String severity = r.getRemindAt() != null && !r.getRemindAt().isAfter(Instant.now())
                    ? "URGENT" : "NORMAL";
            String targetModule = r.getEventId() != null ? "activities" : "projects";
            addSignal(signals, seenIds, new OperationalSignalDto(
                    "reminder-" + r.getId(),
                    "REMINDER",
                    "Active Reminder",
                    severity,
                    r.getTitle(),
                    r.getDescription() != null ? r.getDescription() : "Scheduled reminder",
                    dueLabel,
                    r.getEventId() != null ? "View in Activities →" : "Inspect →",
                    targetModule,
                    r.getId().toString()
            ));
        }

        // 3. Vehicles: Overdue/Due-Soon Maintenance & Expiring/Expired Documents/Insurance
        if (dashboard.vehicles() != null) {
            VehicleAgendaSummaryDto v = dashboard.vehicles();
            if (v.upcomingMaintenance() != null) {
                for (VehicleAgendaSummaryDto.VehicleMaintenanceItemDto m : v.upcomingMaintenance()) {
                    String severity = m.isOverdue() ? "CRITICAL" : "URGENT";
                    String dueLabel = m.isOverdue() ? "Overdue Service" : (m.nextDueAt() != null ? "Due " + m.nextDueAt() : "Service Due Soon");
                    addSignal(signals, seenIds, new OperationalSignalDto(
                            "veh-maint-" + m.id(),
                            "VEHICLE",
                            "Vehicles · Maintenance",
                            severity,
                            m.vehicleName() + " — " + m.itemName(),
                            m.nextDueKm() != null ? "Target: " + m.nextDueKm() + " km" : "Scheduled maintenance alert",
                            dueLabel,
                            "View in Vehicles →",
                            "vehicles",
                            m.id().toString()
                    ));
                }
            }
            if (v.expiringDocuments() != null) {
                for (VehicleAgendaSummaryDto.VehicleDocExpiryDto d : v.expiringDocuments()) {
                    String severity = d.isExpired() || d.daysRemaining() <= 7 ? "CRITICAL" : "URGENT";
                    String dueLabel = d.isExpired() ? "Expired" : (d.daysRemaining() == 0 ? "Expires Today" : d.daysRemaining() + "d Left");
                    addSignal(signals, seenIds, new OperationalSignalDto(
                            "veh-doc-" + d.id(),
                            "VEHICLE",
                            "Vehicles · Compliance",
                            severity,
                            d.vehicleName() + " — " + d.title(),
                            d.docType() + " · Expires " + d.expiryDate(),
                            dueLabel,
                            "View in Vehicles →",
                            "vehicles",
                            d.id().toString()
                    ));
                }
            }
            if (v.upcomingObligations() != null) {
                for (VehicleAgendaSummaryDto.VehicleObligationSummaryDto o : v.upcomingObligations()) {
                    boolean overdue = o.dueDate() != null && o.dueDate().isBefore(today);
                    String severity = overdue ? "CRITICAL" : "URGENT";
                    addSignal(signals, seenIds, new OperationalSignalDto(
                            "veh-obl-" + o.id(),
                            "VEHICLE",
                            "Vehicles · Obligation",
                            severity,
                            o.vehicleName() + " — " + o.obligationType(),
                            (o.status() != null ? o.status() : "PENDING") + (o.dueDate() != null ? " · Due " + o.dueDate() : ""),
                            overdue ? "Overdue" : "Due Soon",
                            "View in Vehicles →",
                            "vehicles",
                            o.id().toString()
                    ));
                }
            }
        }

        // 4. Administration: Obligations, Upcoming Occasions, Appointments (<= 48h), Gadget Maintenance
        if (dashboard.administration() != null) {
            AdministrationAgendaSummaryDto adm = dashboard.administration();
            if (adm.upcomingObligations() != null) {
                for (AdministrationAgendaSummaryDto.AdminObligationSummaryDto o : adm.upcomingObligations()) {
                    long days = o.nextDueDate() != null ? ChronoUnit.DAYS.between(today, o.nextDueDate()) : 30;
                    if (!o.isOverdue() && days > 30) continue;
                    String severity = o.isOverdue() || days <= 3 ? "CRITICAL" : (days <= 14 ? "URGENT" : "NORMAL");
                    String dueLabel = o.isOverdue() ? "Overdue" : (days == 0 ? "Due Today" : days + "d Left");
                    addSignal(signals, seenIds, new OperationalSignalDto(
                            "admin-obl-" + o.id(),
                            "ADMINISTRATION",
                            "Administrative Renewal",
                            severity,
                            o.name(),
                            (o.category() != null ? o.category() + " · " : "") + (o.nextDueDate() != null ? "Due " + o.nextDueDate() : ""),
                            dueLabel,
                            "View in Administration →",
                            "administration",
                            o.id().toString()
                    ));
                }
            }
            if (adm.upcomingDates() != null) {
                for (AdministrationAgendaSummaryDto.AdminImportantDateSummaryDto d : adm.upcomingDates()) {
                    if (d.daysRemaining() > 7) continue;
                    String severity = d.daysRemaining() <= 1 ? "URGENT" : "NORMAL";
                    String dueLabel = d.daysRemaining() == 0 ? "Today" : (d.daysRemaining() == 1 ? "Tomorrow" : "In " + d.daysRemaining() + "d");
                    addSignal(signals, seenIds, new OperationalSignalDto(
                            "admin-date-" + d.id(),
                            "ADMINISTRATION",
                            "Important Occasion",
                            severity,
                            d.title(),
                            d.personName() != null ? d.personName() + " · " + d.dateType() : d.dateType(),
                            dueLabel,
                            "View in Administration →",
                            "administration",
                            d.id().toString()
                    ));
                }
            }
            if (adm.upcomingAppointments() != null) {
                Instant horizon48h = Instant.now().plus(48, ChronoUnit.HOURS);
                for (AdministrationAgendaSummaryDto.AdminAppointmentSummaryDto a : adm.upcomingAppointments()) {
                    if (a.startAt() != null && a.startAt().isAfter(horizon48h)) continue;
                    addSignal(signals, seenIds, new OperationalSignalDto(
                            "admin-appt-" + a.id(),
                            "ADMINISTRATION",
                            "Appointment",
                            "URGENT",
                            a.title(),
                            a.location() != null ? "Location: " + a.location() : "Upcoming appointment",
                            a.startAt() != null ? a.startAt().atZone(resolvedZone).toLocalDate().toString() : "Soon",
                            "View in Administration →",
                            "administration",
                            a.id().toString()
                    ));
                }
            }
            if (adm.upcomingMaintenance() != null) {
                for (AdministrationAgendaSummaryDto.AdminMaintenanceSummaryDto m : adm.upcomingMaintenance()) {
                    boolean overdue = m.dueDate() != null && m.dueDate().isBefore(today);
                    String severity = overdue ? "CRITICAL" : "NORMAL";
                    addSignal(signals, seenIds, new OperationalSignalDto(
                            "admin-maint-" + m.id(),
                            "ADMINISTRATION",
                            "Gadget Maintenance",
                            severity,
                            (m.gadgetName() != null ? m.gadgetName() + " — " : "") + m.title(),
                            m.maintenanceType() + (m.dueDate() != null ? " · Due " + m.dueDate() : ""),
                            overdue ? "Overdue" : "Due Soon",
                            "View in Administration →",
                            "administration",
                            m.id().toString()
                    ));
                }
            }
        }

        // 5. Finance: Overdue/Impending Commitments, Credit Card Due Dates, Budget Cap Breaches
        if (dashboard.finances() != null) {
            FinanceObligationsDto fin = dashboard.finances();
            addCommitmentSignals(signals, seenIds, fin.overdue(), "CRITICAL", "Overdue");
            addCommitmentSignals(signals, seenIds, fin.dueToday(), "URGENT", "Due Today");
            addCommitmentSignals(signals, seenIds, fin.dueSoon(), "NORMAL", "Due Soon");

            if (fin.creditCards() != null) {
                for (CreditCardSummaryDto card : fin.creditCards()) {
                    if (card.paymentDueDate() != null
                            && card.currentBalance() != null
                            && card.currentBalance().compareTo(BigDecimal.ZERO) > 0) {
                        long days = ChronoUnit.DAYS.between(today, card.paymentDueDate());
                        if (days <= 7) {
                            String severity = days < 0 ? "CRITICAL" : (days <= 2 ? "URGENT" : "NORMAL");
                            String dueLabel = days < 0 ? "Overdue" : (days == 0 ? "Due Today" : "In " + days + "d");
                            addSignal(signals, seenIds, new OperationalSignalDto(
                                    "fin-card-" + card.id(),
                                    "FINANCE",
                                    "Finance · Card Due",
                                    severity,
                                    card.cardName() + " Payment Due",
                                    "Balance: ₹" + card.currentBalance().toPlainString(),
                                    dueLabel,
                                    "View in Finance →",
                                    "finance",
                                    card.id().toString()
                            ));
                        }
                    }
                }
            }
        }

        if (dashboard.budget() != null) {
            BudgetSpendingDto budget = dashboard.budget();
            if (budget.consumptionPercent() != null && budget.consumptionPercent() >= 85.0) {
                boolean over = budget.consumptionPercent() >= 100.0;
                addSignal(signals, seenIds, new OperationalSignalDto(
                        "fin-budget-overall",
                        "FINANCE",
                        "Finance · Budget Watch",
                        over ? "CRITICAL" : "URGENT",
                        over ? "Monthly Budget Cap Exceeded" : "Monthly Budget Threshold Alert",
                        String.format("%.1f%% deployed (₹%s / ₹%s)",
                                budget.consumptionPercent(),
                                budget.totalSpent() != null ? budget.totalSpent().toPlainString() : "0",
                                budget.totalBudgeted() != null ? budget.totalBudgeted().toPlainString() : "0"),
                        String.format("%.0f%% used", budget.consumptionPercent()),
                        "View in Finance →",
                        "finance",
                        null
                ));
            }
        }

        // 6. Event Preparation Queue
        try {
            List<Map<String, Object>> prepList = eventService.getPrepQueue("PENDING", 10);
            if (prepList != null) {
                for (Map<String, Object> pq : prepList) {
                    Object idObj = pq.get("id");
                    String idStr = idObj != null ? idObj.toString() : UUID.randomUUID().toString();
                    String title = pq.get("title") != null ? pq.get("title").toString() : "Event Preparation";
                    String prepTitle = pq.get("prepTitle") != null ? pq.get("prepTitle").toString() : "Preparatory checklist active";
                    String dueText = pq.get("prepDueText") != null ? pq.get("prepDueText").toString() : "Upcoming";
                    addSignal(signals, seenIds, new OperationalSignalDto(
                            "prep-" + idStr,
                            "EVENT_PREP",
                            "Event Preparation",
                            "NORMAL",
                            title,
                            prepTitle,
                            dueText,
                            "Open in Activities →",
                            "activities",
                            idStr
                    ));
                }
            }
        } catch (Exception ignored) {
            // Non-fatal
        }

        // Sort CRITICAL -> URGENT -> NORMAL
        signals.sort(Comparator.comparingInt(s -> severityRank(s.severity())));

        int criticalCount = (int) signals.stream()
                .filter(s -> "CRITICAL".equalsIgnoreCase(s.severity()) || "URGENT".equalsIgnoreCase(s.severity()))
                .count();

        return new OperationalSignalsResponse(signals.size(), criticalCount, signals);
    }

    private void addTaskSignals(List<OperationalSignalDto> signals, Set<String> seenIds,
                                List<TaskSummaryDto> tasks, String severity, String dueLabel) {
        if (tasks == null) return;
        for (TaskSummaryDto t : tasks) {
            addSingleTaskSignal(signals, seenIds, t, severity, dueLabel);
        }
    }

    private void addSingleTaskSignal(List<OperationalSignalDto> signals, Set<String> seenIds,
                                     TaskSummaryDto t, String severity, String dueLabel) {
        if (t == null || t.id() == null || "COMPLETED".equalsIgnoreCase(t.status())) return;
        addSignal(signals, seenIds, new OperationalSignalDto(
                "task-" + t.id(),
                "TASK",
                "Priority Task · " + (t.projectName() != null ? t.projectName() : "Projects"),
                severity,
                t.title(),
                t.priority() != null ? "Priority: " + t.priority() : "Scheduled task",
                dueLabel,
                "View in Projects →",
                "projects",
                t.id().toString()
        ));
    }

    private void addCommitmentSignals(List<OperationalSignalDto> signals, Set<String> seenIds,
                                      List<CommitmentSummaryDto> commitments, String severity, String dueLabel) {
        if (commitments == null) return;
        for (CommitmentSummaryDto c : commitments) {
            addSignal(signals, seenIds, new OperationalSignalDto(
                    "fin-comm-" + c.id(),
                    "FINANCE",
                    "Finance · Commitment",
                    severity,
                    c.name(),
                    "Amount: ₹" + (c.amount() != null ? c.amount().toPlainString() : "0") +
                            (c.dueDate() != null ? " · Due " + c.dueDate() : ""),
                    dueLabel,
                    "View in Finance →",
                    "finance",
                    c.id().toString()
            ));
        }
    }

    private void addSignal(List<OperationalSignalDto> signals, Set<String> seenIds, OperationalSignalDto dto) {
        if (seenIds.add(dto.id())) {
            signals.add(dto);
        }
    }

    private int severityRank(String severity) {
        if ("CRITICAL".equalsIgnoreCase(severity)) return 0;
        if ("URGENT".equalsIgnoreCase(severity)) return 1;
        return 2;
    }
}
