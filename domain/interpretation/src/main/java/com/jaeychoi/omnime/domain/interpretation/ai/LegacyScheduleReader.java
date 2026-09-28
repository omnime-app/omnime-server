package com.jaeychoi.omnime.domain.interpretation.ai;

import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;

import lombok.RequiredArgsConstructor;

/** 지시문 하나({@link SchedulePrompt})로 읽는 지금 방식. */
@RequiredArgsConstructor
public class LegacyScheduleReader implements ScheduleReader {

    private final AiGateway aiGateway;
    private final int maxEvents;

    @Override
    public Reading read(Input input) {
        SchedulePrompt prompt =
                new SchedulePrompt(input.now(), maxEvents, input.split().hint());
        AiResponse response = aiGateway.generate(new AiRequest(
                prompt.text(),
                input.split().input(),
                input.imageUrls(),
                new AiCaller(input.userId(), SchedulePrompt.VERSION, input.automatic())));
        return new Reading(response.content(), response.model(), SchedulePrompt.VERSION);
    }
}
