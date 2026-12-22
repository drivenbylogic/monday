package com.monday.app.core.dto;

import java.util.List;

public record OperationalSignalsResponse(
        int totalCount,
        int criticalCount,
        List<OperationalSignalDto> signals
) {}
