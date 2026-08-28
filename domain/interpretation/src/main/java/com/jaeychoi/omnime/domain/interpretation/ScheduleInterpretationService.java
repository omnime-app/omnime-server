package com.jaeychoi.omnime.domain.interpretation;

import java.net.URI;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

public class ScheduleInterpretationService {

    private static final String SYSTEM_PROMPT =
            """
            You extract calendar schedules from multimodal user input.
            Return JSON only with these fields:
            title, startAt, endAt, location, confidence.
            startAt/endAt must be ISO-8601 offset date-time when known.
            confidence must be between 0 and 1.
            Do not invent missing facts.
            """;

    private final AiGateway aiGateway;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    public ScheduleInterpretationService(AiGateway aiGateway) {
        this.aiGateway = aiGateway;
    }

    public ScheduleDraft interpret(String text, List<URI> imageUrls) {
        String raw = aiGateway.generate(new AiRequest(SYSTEM_PROMPT, text, imageUrls));
        try {
            return objectMapper.readValue(stripCodeFence(raw), ScheduleDraft.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("AI returned an invalid schedule response", e);
        }
    }

    private String stripCodeFence(String value) {
        String trimmed = value.trim();
        if (!trimmed.startsWith("```")) return trimmed;
        int firstNewLine = trimmed.indexOf('\n');
        int lastFence = trimmed.lastIndexOf("```");
        return trimmed.substring(firstNewLine + 1, lastFence).trim();
    }
}
