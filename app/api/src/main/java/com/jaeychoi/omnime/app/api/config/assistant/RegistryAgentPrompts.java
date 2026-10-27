package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.Clock;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

import com.jaeychoi.omnime.domain.assistant.AgentPrompts;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptRegistry;

import lombok.RequiredArgsConstructor;

/** 에이전트 지시문을 지금의 지시문 판(카탈로그·DB 판)에서 꺼낸다. 오늘·시간대는 글 맨 끝 한 줄에만 들어간다. */
@RequiredArgsConstructor
public final class RegistryAgentPrompts implements AgentPrompts {
    private static final DateTimeFormatter TODAY =
            DateTimeFormatter.ofPattern("yyyy-MM-dd (EEE) HH:mm", Locale.ENGLISH);

    private final PromptRegistry registry;
    private final UserTimezoneResolver timezones;
    private final Clock clock;

    @Override
    public String textOf(String promptKey, ToolContext context) {
        ZoneId zone = timezones.timezoneOf(context.principal().userId());
        return registry.current()
                .text(promptKey, Map.of("today", clock.instant().atZone(zone).format(TODAY), "zone", zone.getId()));
    }

    public String versionOf(String promptKey) {
        return registry.current().version(promptKey);
    }
}
