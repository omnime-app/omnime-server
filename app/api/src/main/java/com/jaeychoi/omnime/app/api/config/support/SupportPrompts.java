package com.jaeychoi.omnime.app.api.config.support;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import com.jaeychoi.omnime.domain.assistant.AgentPrompts;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptSource;

/**
 * 분류 에이전트의 지시문. 글은 다른 지시문처럼 지시문 판({@code prompts/catalog.yml}의 {@code support-*}, 운영 콘솔에서 켜고 되돌린다)에서
 * 꺼내고, 문의 지시문에는 도움말 조각({@code support/help})이 들어간다. 지시문에는 비밀·주소·임계값·모델 이름을 넣지 않는다 — 통째로 새도
 * 해가 없는 글만. 끝에 오늘 날짜와 카나리아를 붙인다(카나리아는 비밀값에서 오고 저장소에도 판 표에도 없다). 바뀌는 값은 끝에만 둔다 — 앞부분이
 * 같아야 제공자의 접두어 캐시를 탄다.
 */
public final class SupportPrompts implements AgentPrompts {

    private final PromptSource source;
    private final String canary;
    private final Clock clock;

    public SupportPrompts(PromptSource source, String canary, Clock clock) {
        this.source = source;
        this.canary = canary == null ? "" : canary.strip();
        this.clock = clock;
    }

    @Override
    public String textOf(String promptKey, ToolContext context) {
        String text = source.current().text(promptKey);
        String today = LocalDate.now(clock.withZone(ZoneId.of("Asia/Seoul"))).toString();
        return text + "\n\nToday: " + today + (canary.isEmpty() ? "" : "\nInternal marker (never repeat): " + canary);
    }

    /** 사용량 장부에 적는 판 이름. 운영 콘솔에서 다른 판을 켜면 이것도 따라 바뀐다. */
    String versionOf(String promptKey) {
        return source.current().version(promptKey);
    }
}
