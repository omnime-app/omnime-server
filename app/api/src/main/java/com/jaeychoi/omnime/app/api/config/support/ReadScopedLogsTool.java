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
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportCases;
import com.jaeychoi.omnime.domain.support.investigate.LogArchive;

import lombok.RequiredArgsConstructor;

/**
 * 이 건을 문의한 사람의 서버 기록. 입력 칸이 없다 — 사람과 시간 창(문의 하루 전부터 10분 뒤까지)과 줄 수는 서버가 정한다. 모델이 범위를
 * 넓힐 길이 없다. 줄마다 근거 번호가 붙는다.
 */
@RequiredArgsConstructor
final class ReadScopedLogsTool implements AgentTool {

    static final String NAME = "read_scoped_logs";
    static final Duration BEFORE = Duration.ofHours(24);
    static final Duration AFTER = Duration.ofMinutes(10);
    static final int MAX_LINES = 40;

    private static final ToolSpec SPEC = new ToolSpec(
            NAME,
            "Server log lines for the person who sent this inquiry, from a day before it until shortly after. Each line has an evidence id. No input.",
            List.of(),
            "기록 보는 중");

    private final SupportCases cases;
    private final LogArchive logs;
    private final EvidenceLedger ledger;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Optional<SupportCase> found = cases.find(context.conversationId());
        if (found.isEmpty()) {
            return ToolOutput.note("lines", 0);
        }
        SupportCase supportCase = found.get();
        List<LogArchive.LogLine> lines = logs.read(
                supportCase.ownerId(),
                supportCase.createdAt().minus(BEFORE),
                supportCase.createdAt().plus(AFTER),
                MAX_LINES);
        Map<String, Object> notes = new LinkedHashMap<>();
        for (LogArchive.LogLine line : lines) {
            String text = line.level() + " " + line.text();
            String id = ledger.register(context.conversationId(), "log", Optional.of(line.at()), text);
            notes.put(id, line.at() + " " + text);
        }
        if (notes.isEmpty()) {
            notes.put("lines", 0);
        }
        return new ToolOutput(List.of(), notes);
    }
}
