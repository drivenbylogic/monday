package com.monday.app.administration.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record UpdateImportantDateRequest(
        String title,
        String description,
        LocalDate date,
        String dateType,
        UUID personId,
        List<UUID> personIds,
        String recurrenceType,
        String recurrenceRule,
        Integer reminderLeadDays
) {
    /**
     * Returns deduplicated person IDs when explicitly provided, or null if neither
     * personIds nor personId was supplied in the update payload.
     */
    public List<UUID> resolvePersonIdsOrNull() {
        if (personIds != null) {
            return personIds.stream().filter(Objects::nonNull).distinct().toList();
        }
        if (personId != null) {
            return List.of(personId);
        }
        return null;
    }
}
