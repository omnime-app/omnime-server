package com.jaeychoi.omnime.app.api.config.support;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.support.SupportCases;

import lombok.RequiredArgsConstructor;

/** 이 건을 문의한 사람이 연결한 메신저의 상태(제공자·상태·연결한 때·끊긴 까닭). 토큰·계정 이름은 싣지 않는다. 입력 칸이 없다. */
@RequiredArgsConstructor
final class GetConnectionStatusTool implements AgentTool {

    static final String NAME = "get_connection_status";

    private static final ToolSpec SPEC = new ToolSpec(
            NAME,
            "Status of this person's messenger connections (provider, status, connected at, disconnect reason). Each has an evidence id. No input.",
            List.of(),
            "연동 상태 보는 중");

    private final SupportCases cases;
    private final IntegrationConnectionRepository connections;
    private final EvidenceLedger ledger;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Map<String, Object> notes = new LinkedHashMap<>();
        cases.find(context.conversationId()).ifPresent(supportCase -> {
            for (IntegrationConnection connection : connections.findAllByUserId(supportCase.ownerId())) {
                String text = connection.providerKey() + " " + connection.status()
                        + (connection.disconnectReason() == null ? "" : " reason=" + connection.disconnectReason());
                notes.put(
                        ledger.register(
                                context.conversationId(),
                                "connections",
                                Optional.ofNullable(connection.connectedAt()),
                                text),
                        text);
            }
        });
        if (notes.isEmpty()) {
            notes.put("connections", 0);
        }
        return new ToolOutput(List.of(), notes);
    }
}
