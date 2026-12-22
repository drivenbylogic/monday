package com.monday.app.core.dto;

public record OperationalSignalDto(
        String id,
        String category,
        String moduleLabel,
        String severity,
        String title,
        String subtitle,
        String dueLabel,
        String actionLabel,
        String targetModule,
        String entityId
) {}
