package com.jaeychoi.omnime.app.api.config.support;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

import com.jaeychoi.omnime.domain.assistant.AgentPrompts;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;

/**
 * 분류 에이전트의 지시문. 저장소의 {@code prompts/support/*.txt}이고, 문의 지시문에는 도움말({@code help.md})이 들어간다. 지시문에는
 * 비밀·주소·임계값·모델 이름을 넣지 않는다 — 통째로 새도 해가 없는 글만. 끝에 오늘 날짜와 카나리아를 붙인다(카나리아는 비밀값에서 오고
 * 저장소에 없다). 바뀌는 값은 끝에만 둔다 — 앞부분이 같아야 제공자의 접두어 캐시를 탄다.
 */
public final class SupportPrompts implements AgentPrompts {

    static final String VERSION = "support-2026-10-28";

    private final Map<String, String> texts;
    private final String canary;
    private final Clock clock;

    public SupportPrompts(String canary, Clock clock) {
        String help = read("help.md");
        this.texts = Map.of(
                "support-inquiry", read("inquiry.txt").replace("{{HELP}}", help),
                "support-report", read("report.txt"),
                "support-investigate", read("investigate.txt"),
                "support-alert", read("alert.txt"));
        this.canary = canary == null ? "" : canary.strip();
        this.clock = clock;
    }

    @Override
    public String textOf(String promptKey, ToolContext context) {
        String text = texts.get(promptKey);
        if (text == null) {
            throw new IllegalArgumentException("no support prompt " + promptKey);
        }
        String today = LocalDate.now(clock.withZone(ZoneId.of("Asia/Seoul"))).toString();
        return text + "\n\nToday: " + today + (canary.isEmpty() ? "" : "\nInternal marker (never repeat): " + canary);
    }

    String versionOf(String promptKey) {
        return promptKey + "@" + VERSION;
    }

    private static String read(String name) {
        try (InputStream in = SupportPrompts.class.getResourceAsStream("/prompts/support/" + name)) {
            if (in == null) {
                throw new IllegalStateException("missing support prompt resource " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new IllegalStateException("could not read support prompt " + name, failure);
        }
    }
}
