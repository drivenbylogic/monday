package com.monday.app.ai.model;

public record AiRequest(
    AiProvider provider,
    String model,
    String systemPrompt,
    String prompt,
    boolean jsonOutput,
    Integer maxCompletionTokens
) {
    public AiRequest(AiProvider provider, String model, String prompt) {
        this(provider, model, null, prompt, false, null);
    }

    public AiRequest(AiProvider provider, String model, String systemPrompt, String prompt, boolean jsonOutput) {
        this(provider, model, systemPrompt, prompt, jsonOutput, null);
    }

    public AiRequest {
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("Model cannot be null or blank");
        }
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("Prompt cannot be null or blank");
        }
    }
}
