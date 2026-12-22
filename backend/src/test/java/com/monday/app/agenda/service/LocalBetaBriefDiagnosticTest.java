package com.monday.app.agenda.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.monday.app.agenda.dto.BetaDailyBriefResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.time.ZoneId;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_LOCAL_BRIEF_DIAG", matches = "true")
class LocalBetaBriefDiagnosticTest {

    @Autowired
    private BetaBriefGenerationService betaBriefGenerationService;

    @Test
    void runLiveLocalDbDiagnostic() throws Exception {
        ZoneId ist = ZoneId.of("Asia/Kolkata");
        LocalDate today = LocalDate.now(ist);
        BetaDailyBriefResponse response = betaBriefGenerationService.generateBrief(today, ist, true);

        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .enable(SerializationFeature.INDENT_OUTPUT);

        System.out.println("=== LIVE LOCAL DB GENERATION MODE: " + response.generationMode() + " ===");
        System.out.println("=== LIVE LOCAL DB STATUS: " + response.status() + " ===");
        System.out.println("=== LIVE LOCAL DB SNAPSHOT ===");
        System.out.println(mapper.writeValueAsString(response.snapshot()));
        System.out.println("=== LIVE LOCAL DB BRIEFING ===");
        System.out.println(mapper.writeValueAsString(response.briefing()));
    }
}
