package com.jaeychoi.omnime.app.api.config.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.app.api.config.assistant.LoggedToolCalls;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.AgentRunner;
import com.jaeychoi.omnime.domain.assistant.InMemoryConversationRefs;
import com.jaeychoi.omnime.domain.assistant.ScriptedAgentModel;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptSource;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.InMemorySupportCases;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.investigate.EvidenceCheck;
import com.jaeychoi.omnime.domain.support.investigate.Investigation;
import com.jaeychoi.omnime.domain.support.investigate.LogArchive;
import com.jaeychoi.omnime.domain.support.investigate.SubmittedInvestigation;
import com.jaeychoi.omnime.domain.support.investigate.UserGuidance;
import com.jaeychoi.omnime.domain.support.ops.CaseDetails;

/**
 * 조사 에이전트 한 바퀴 — 기록은 건 주인의 것을 서버가 정한 창으로만 읽고, 줄마다 서버가 근거 번호를 매기고, 모델이 지어낸 번호는 걸러진다.
 */
class AgentCaseInvestigatorTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");

    private final ObjectMapper json = new ObjectMapper();
    private final InMemorySupportCases cases = new InMemorySupportCases();
    private final UUID owner = UUID.randomUUID();
    private final List<UUID> askedFor = new ArrayList<>();
    private final List<Instant[]> windows = new ArrayList<>();

    @Test
    void readsOnlyTheOwnersLogsInTheServerWindowAndNumbersTheEvidence() throws Exception {
        SupportCase opened = cases.put(new SupportCase(
                UUID.randomUUID(),
                CaseKind.INQUIRY,
                Optional.of(UUID.randomUUID()),
                Optional.empty(),
                owner,
                CaseState.INVESTIGATING,
                2,
                CaseTopic.BUG,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                0,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                NOW));
        LogArchive logs = new LogArchive() {
            @Override
            public List<LogArchive.LogLine> read(UUID userId, Instant from, Instant to, int max) {
                askedFor.add(userId);
                windows.add(new Instant[] {from, to});
                return List.of(new LogArchive.LogLine(
                        NOW.minusSeconds(3600), "ERROR", "r1", "calendar token refresh failed: invalid_grant"));
            }

            @Override
            public List<LogArchive.LogLine> readAround(Optional<String> requestId, Instant from, Instant to, int max) {
                throw new AssertionError("a case investigation never reads around an alert");
            }
        };
        TriageInbox inbox = new TriageInbox();
        EvidenceLedger ledger = new EvidenceLedger();
        ScriptedAgentModel model = new ScriptedAgentModel()
                .then(AgentModelReply.calls(
                        new ToolCall("c1", "read_scoped_logs", json.readTree("{\"user\":\"someone-else\"}"))))
                .then(AgentModelReply.calls(new ToolCall("c2", "read_scoped_logs", json.readTree("{}"))))
                .then(
                        AgentModelReply.calls(
                                new ToolCall(
                                        "c3",
                                        "submit_investigation",
                                        json.readTree(
                                                """
                        {"findings":["[e1] 08:00에 캘린더 토큰 갱신이 실패했다","[e7] 지어낸 근거"],
                         "gaps":["사용자가 권한을 거뒀는지는 기록에 없다"],
                         "guidance":"RECONNECT_CALENDAR","guidance_evidence":["e1"]}"""))));
        ToolGate gate = new ToolGate(
                List.of(
                        new ReadScopedLogsTool(cases, logs, ledger),
                        new GetRequestHistoryTool(cases, null, ledger),
                        new GetConnectionStatusTool(cases, null, ledger),
                        new SubmitInvestigationTool(inbox, ledger)),
                new InMemoryConversationRefs(),
                (principal, kind, entityId) -> false,
                new LoggedToolCalls(),
                json);
        AgentCaseInvestigator investigator = new AgentCaseInvestigator(
                new AgentRunner(
                        model,
                        gate,
                        new SupportPrompts(PromptSource.bundled(), "", Clock.fixed(NOW, ZoneOffset.UTC)),
                        (context, label) -> {}),
                inbox,
                ledger,
                new CaseDetails() {
                    @Override
                    public Optional<CaseDetails.Inquiry> inquiry(UUID inquiryId) {
                        return Optional.of(new CaseDetails.Inquiry("동기화가 멈춰요", "어제부터 안 들어와요", "BUG", NOW));
                    }

                    @Override
                    public Optional<CaseDetails.Report> report(SupportCase.ReportTarget target) {
                        return Optional.empty();
                    }
                },
                null);

        Optional<SubmittedInvestigation> submitted = investigator.investigate(opened);
        Investigation result = new EvidenceCheck().verify(submitted.orElseThrow());

        assertThat(askedFor).containsOnly(owner);
        assertThat(windows).allSatisfy(window -> {
            assertThat(window[0]).isEqualTo(NOW.minus(ReadScopedLogsTool.BEFORE));
            assertThat(window[1]).isEqualTo(NOW.plus(ReadScopedLogsTool.AFTER));
        });
        assertThat(result.findings())
                .extracting(Investigation.Finding::statement)
                .containsExactly("08:00에 캘린더 토큰 갱신이 실패했다");
        assertThat(result.droppedUnsupported()).isEqualTo(1);
        assertThat(result.guidance()).isEqualTo(UserGuidance.RECONNECT_CALENDAR);
        assertThat(model.requests()).allSatisfy(request -> assertThat(request.tools())
                .extracting(tool -> tool.name())
                .containsExactlyInAnyOrder(
                        "read_scoped_logs", "get_request_history", "get_connection_status", "submit_investigation"));
    }
}
