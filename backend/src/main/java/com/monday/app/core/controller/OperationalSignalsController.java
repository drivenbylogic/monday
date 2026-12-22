package com.monday.app.core.controller;

import com.monday.app.core.dto.OperationalSignalsCountResponse;
import com.monday.app.core.dto.OperationalSignalsResponse;
import com.monday.app.core.service.OperationalSignalsService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.ZoneId;

@RestController
@RequestMapping("/api/v1/signals")
public class OperationalSignalsController {

    private final OperationalSignalsService signalsService;

    public OperationalSignalsController(OperationalSignalsService signalsService) {
        this.signalsService = signalsService;
    }

    @GetMapping
    public ResponseEntity<OperationalSignalsResponse> getSignals(
            @RequestParam(required = false) String timezone) {
        ZoneId zoneId = resolveZone(timezone);
        return ResponseEntity.ok(signalsService.getSignals(zoneId));
    }

    @GetMapping("/count")
    public ResponseEntity<OperationalSignalsCountResponse> getSignalCounts(
            @RequestParam(required = false) String timezone) {
        ZoneId zoneId = resolveZone(timezone);
        return ResponseEntity.ok(signalsService.getSignalCounts(zoneId));
    }

    private ZoneId resolveZone(String timezone) {
        if (timezone != null && !timezone.isBlank()) {
            try {
                return ZoneId.of(timezone.trim());
            } catch (Exception ignored) {
                // Fall back to system default
            }
        }
        return ZoneId.systemDefault();
    }
}
