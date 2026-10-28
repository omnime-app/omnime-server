package com.jaeychoi.omnime.app.api.config.support;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.AgentRunner;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.support.investigate.AlertInvestigator;
import com.jaeychoi.omnime.domain.support.investigate.SubmittedInvestigation;
import com.jaeychoi.omnime.domain.support.ops.ButtonIds;

import lombok.RequiredArgsConstructor;

/**
 * 에러 알림 조사 에이전트를 돌린다. 사용자가 없는 일이라 신원은 운영 자리({@link #OPS})다 — 사용량 장부에는 남지 않는다(장부는 사람 몫으로만
 * 적는다). 대화 id는 실행마다 서버가 만들고, 범위는 그 id로만 찾는다.
 */
@RequiredArgsConstructor
public final class AgentAlertInvestigator implements AlertInvestigator {

    /** 운영 자리. 어느 사용자와도 겹치지 않는 값이다. */
    static final UUID OPS = new UUID(0L, 0L);

    private final AgentRunner runner;
    private final TriageInbox inbox;
    private final EvidenceLedger ledger;
    private final AlertScopes scopes;

    @Override
    public Optional<SubmittedInvestigation> investigate(ButtonIds.AlertButton alert) {
        UUID conversation = UUID.randomUUID();
        scopes.open(conversation, alert);
        try {
            ToolContext context = ToolContext.root(
                    AgentPrincipal.of(OPS, AgentChannel.SUPPORT), conversation, SupportAgents.ALERT.key());
            String text =
                    "서버 에러 알림 시각: " + alert.at() + "\n요청: " + alert.requestId().orElse("없음(워커)");
            runner.run(SupportAgents.ALERT, context, List.of(), text);
            return inbox.take(conversation, SubmittedInvestigation.class);
        } finally {
            scopes.close(conversation);
            ledger.clear(conversation);
            inbox.clear(conversation);
        }
    }
}
