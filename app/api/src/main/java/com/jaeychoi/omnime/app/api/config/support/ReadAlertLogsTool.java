package com.jaeychoi.omnime.app.api.config.support;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.support.investigate.LogArchive;
import com.jaeychoi.omnime.domain.support.ops.ButtonIds;

import lombok.RequiredArgsConstructor;

/**
 * 에러 알림 무렵의 서버 기록 — 그 요청의 줄, 요청이 없으면(워커) 그 무렵의 WARN·ERROR 줄. 입력 칸이 없다: 시간 창(알림 10분 전~2분
 * 뒤)과 줄 수는 서버가 정한다. 줄마다 근거 번호가 붙는다.
 */
@RequiredArgsConstructor
final class ReadAlertLogsTool implements AgentTool {

    static final String NAME = "read_alert_logs";
    static final Duration BEFORE = Duration.ofMinutes(10);
    static final Duration AFTER = Duration.ofMinutes(2);
    static final int MAX_LINES = 40;

    private static final ToolSpec SPEC = new ToolSpec(
            NAME,
            "Server log lines around this error alert: the request's lines, or warnings and errors at that time when there is no request. Each line has an evidence id. No input.",
            List.of(),
            "기록 보는 중");

    private final AlertScopes scopes;
    private final LogArchive logs;
    private final EvidenceLedger ledger;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Optional<ButtonIds.AlertButton> scope = scopes.of(context.conversationId());
        Map<String, Object> notes = new LinkedHashMap<>();
        scope.ifPresent(alert -> {
            for (LogArchive.LogLine line : logs.readAround(
                    alert.requestId(), alert.at().minus(BEFORE), alert.at().plus(AFTER), MAX_LINES)) {
                String text = line.level() + " [" + line.requestId() + "] " + line.text();
                notes.put(
                        ledger.register(context.conversationId(), "log", Optional.of(line.at()), text),
                        line.at() + " " + text);
            }
        });
        if (notes.isEmpty()) {
            notes.put("lines", 0);
        }
        return new ToolOutput(List.of(), notes);
    }
}
