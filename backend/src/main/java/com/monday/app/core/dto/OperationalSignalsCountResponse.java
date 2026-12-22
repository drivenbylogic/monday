package com.monday.app.core.dto;

public record OperationalSignalsCountResponse(
        int totalCount,
        int criticalCount
) {}
