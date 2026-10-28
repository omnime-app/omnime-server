package com.jaeychoi.omnime.app.api.config.support;

import java.time.Duration;
import java.util.Set;

import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentLimits;

/**
 * 문의·신고 분류 에이전트. 앱의 Omni와 <b>다른 관문</b>에서 돌고, 그 관문에는 아래 도구만 있다 — 모델이 Omni의 도구 이름을 대도 없는
 * 도구다. 둘 다 말로 답하지 않는다: 결과는 제출 도구로만 받고, 사용자에게 갈 글은 코드가 틀을 씌우고 검사한 뒤에만 쓰인다.
 *
 * <ul>
 *   <li>문의: 문의한 사람 본인의 사용량만 볼 수 있다. 도움말은 지시문에 있다
 *   <li>신고: 신고된 칸과 책임자의 신고·차단 수만 본다. 사용자에게 갈 글을 쓰는 칸이 아예 없다
 * </ul>
 */
public final class SupportAgents {

    public static final String INQUIRY_TOOLS_GET_USAGE = "get_usage";

    public static final AgentDefinition INQUIRY = new AgentDefinition(
            "support_inquiry",
            "support-inquiry",
            Set.of(INQUIRY_TOOLS_GET_USAGE, SubmitInquiryTriageTool.NAME),
            new AgentLimits(4, 2, 4, 2000, Duration.ofSeconds(30)),
            false);

    public static final AgentDefinition REPORT = new AgentDefinition(
            "support_report",
            "support-report",
            Set.of(GetReportedContentTool.NAME, GetSubjectHistoryTool.NAME, SubmitReportTriageTool.NAME),
            new AgentLimits(4, 3, 5, 3000, Duration.ofSeconds(30)),
            false);

    /**
     * 조사: 문의한 사람의 서버 기록·Omni 요청 상태·메신저 연동 상태만 본다. 범위(사람·시간 창·줄 수)는 서버가 정하고 도구에 넓힐 칸이 없다.
     * 결과는 근거 번호를 단 것만 남는다.
     */
    public static final AgentDefinition INVESTIGATE = new AgentDefinition(
            "support_investigate",
            "support-investigate",
            Set.of(
                    ReadScopedLogsTool.NAME,
                    GetRequestHistoryTool.NAME,
                    GetConnectionStatusTool.NAME,
                    SubmitInvestigationTool.NAME),
            new AgentLimits(6, 3, 8, 6000, Duration.ofSeconds(45)),
            false);

    /** 서버 에러 알림 조사: 그 무렵의 서버 기록만. 사용자가 없고 사용자에게 갈 글도 없다. */
    public static final AgentDefinition ALERT = new AgentDefinition(
            "support_alert",
            "support-alert",
            Set.of(ReadAlertLogsTool.NAME, SubmitInvestigationTool.NAME),
            new AgentLimits(4, 2, 4, 6000, Duration.ofSeconds(45)),
            false);

    private SupportAgents() {}
}
