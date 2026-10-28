package com.jaeychoi.omnime.app.api.config.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantAgents;
import com.jaeychoi.omnime.app.api.config.assistant.LoggedToolCalls;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.InMemoryConversationRefs;
import com.jaeychoi.omnime.domain.assistant.ScriptedAgentModel;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.ops.CaseDetails;
import com.jaeychoi.omnime.domain.support.triage.InquiryTriage;

/**
 * 분류 에이전트는 앱의 Omni와 다른 관문에서, 정해 둔 도구만으로 돈다 — 구조로 고정한다. 그리고 가짜 모델로 한 바퀴 돌려 제출 도구로만 결과를
 * 받는지, 신원이 건 주인인지, 모델이 지어낸 도구가 실행되지 않는지 본다.
 */
class SupportTriageAgentsTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");
    private static final Set<String> SUPPORT_TOOL_NAMES = Set.of(
            "get_usage",
            "submit_inquiry_triage",
            "read_scoped_logs",
            "get_request_history",
            "get_connection_status",
            "submit_investigation",
            "read_alert_logs",
            "get_reported_content",
            "get_subject_history",
            "submit_report_triage");

    private final ObjectMapper json = new ObjectMapper();
    private final UUID owner = UUID.randomUUID();
    private final UUID stranger = UUID.randomUUID();

    @Test
    void sharesNoToolWithTheAppAssistantExceptReadingOnesOwnUsage() {
        Set<String> appTools = new HashSet<>();
        for (AgentDefinition definition : List.of(
                AssistantAgents.GUIDE,
                AssistantAgents.GUIDE_READ_ONLY,
                AssistantAgents.SCHEDULE,
                AssistantAgents.TEAM,
                AssistantAgents.ANALYZE,
                AssistantAgents.MESSENGER)) {
            appTools.addAll(definition.toolNames());
        }

        Set<String> shared =
                SUPPORT_TOOL_NAMES.stream().filter(appTools::contains).collect(Collectors.toSet());

        assertThat(shared).containsExactly("get_usage");
    }

    @Test
    void eachAgentReachesOnlyItsOwnTools() {
        assertThat(SupportAgents.INQUIRY.toolNames()).containsExactlyInAnyOrder("get_usage", "submit_inquiry_triage");
        assertThat(SupportAgents.REPORT.toolNames())
                .containsExactlyInAnyOrder("get_reported_content", "get_subject_history", "submit_report_triage");
        assertThat(SupportAgents.INVESTIGATE.toolNames())
                .containsExactlyInAnyOrder(
                        "read_scoped_logs", "get_request_history", "get_connection_status", "submit_investigation");
        assertThat(SUPPORT_TOOL_NAMES)
                .containsAll(SupportAgents.INQUIRY.toolNames())
                .containsAll(SupportAgents.REPORT.toolNames())
                .containsAll(SupportAgents.INVESTIGATE.toolNames());
        assertThat(SupportAgents.INVESTIGATE.answersInWords()).isFalse();
        assertThat(SupportAgents.ALERT.toolNames())
                .containsExactlyInAnyOrder("read_alert_logs", "submit_investigation");
        assertThat(SUPPORT_TOOL_NAMES).containsAll(SupportAgents.ALERT.toolNames());
        assertThat(SupportAgents.INQUIRY.answersInWords()).isFalse();
        assertThat(SupportAgents.REPORT.answersInWords()).isFalse();
    }

    @Test
    void theReportAgentHasNowhereToWriteWordsForUsers() {
        ToolSpec submit = new SubmitReportTriageTool(new TriageInbox()).spec();

        assertThat(submit.params())
                .extracting(param -> param.name())
                .containsExactlyInAnyOrder("action", "suspend_days", "ops_reason");
    }

    @Test
    void takesTheTriageOnlyFromTheSubmitToolAndRunsAsTheCaseOwner() throws Exception {
        TriageInbox inbox = new TriageInbox();
        RecordingUsage usage = new RecordingUsage();
        ScriptedAgentModel model = new ScriptedAgentModel()
                .then(AgentModelReply.calls(new ToolCall("c1", "get_usage", json.readTree("{}"))))
                .then(AgentModelReply.calls(new ToolCall("c2", "list_schedules", json.readTree("{}"))))
                .then(
                        AgentModelReply.calls(
                                new ToolCall(
                                        "c3",
                                        "submit_inquiry_triage",
                                        json.readTree(
                                                """
                                {"topic":"MY_STATUS","confidence":91,"ops_reason":"사용량 질문",
                                 "empathy":"남은 횟수가 궁금하셨을 것 같습니다.","answer":"이번 달은 12번 남았습니다.","closing":"더 쉽게 쓰실 수 있는"}"""))))
                .then(AgentModelReply.answer("이 말은 버려진다"));
        ToolGate gate = new ToolGate(
                List.of(usage, new SubmitInquiryTriageTool(inbox)),
                new InMemoryConversationRefs(),
                (principal, kind, entityId) -> false,
                new LoggedToolCalls(),
                json);
        SupportPrompts prompts = new SupportPrompts("zq-canary", Clock.fixed(NOW, ZoneOffset.UTC));
        AgentCaseTriager triager = SupportTriageAgents.triagerFor(model, gate, prompts, inbox, details());

        Optional<InquiryTriage> triage = triager.triageInquiry(inquiryCase());

        assertThat(triage).hasValueSatisfying(result -> {
            assertThat(result.topic()).isEqualTo(CaseTopic.MY_STATUS);
            assertThat(result.confidence()).isEqualTo(91);
            assertThat(result.answer()).contains("12번");
        });
        assertThat(usage.askedFor).containsExactly(owner);
        assertThat(model.requests()).allSatisfy(request -> {
            assertThat(request.principal().userId()).isEqualTo(owner);
            assertThat(request.principal().channel()).isEqualTo(AgentChannel.SUPPORT);
            assertThat(request.tools())
                    .extracting(ToolSpec::name)
                    .containsExactlyInAnyOrder("get_usage", "submit_inquiry_triage");
        });
        assertThat(model.everythingSent()).doesNotContain(stranger.toString());
        assertThat(model.requests().getFirst().systemPrompt())
                .contains("설정 › 동기화 › 캘린더")
                .contains("zq-canary");
    }

    @Test
    void returnsNothingWhenTheModelNeverSubmits() {
        TriageInbox inbox = new TriageInbox();
        ScriptedAgentModel model = new ScriptedAgentModel().then(AgentModelReply.answer("제가 답해 드릴게요"));
        ToolGate gate = new ToolGate(
                List.of(new RecordingUsage(), new SubmitInquiryTriageTool(inbox)),
                new InMemoryConversationRefs(),
                (principal, kind, entityId) -> false,
                new LoggedToolCalls(),
                json);
        AgentCaseTriager triager = SupportTriageAgents.triagerFor(
                model, gate, new SupportPrompts("", Clock.fixed(NOW, ZoneOffset.UTC)), inbox, details());

        assertThat(triager.triageInquiry(inquiryCase())).isEmpty();
    }

    private SupportCase inquiryCase() {
        return new SupportCase(
                UUID.randomUUID(),
                CaseKind.INQUIRY,
                Optional.of(UUID.randomUUID()),
                Optional.empty(),
                owner,
                CaseState.TRIAGING,
                0,
                CaseTopic.UNKNOWN,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                0,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                NOW);
    }

    private static CaseDetails details() {
        return new CaseDetails() {
            @Override
            public Optional<CaseDetails.Inquiry> inquiry(UUID inquiryId) {
                return Optional.of(new CaseDetails.Inquiry("남은 횟수", "이번 달 몇 번 남았나요", "ETC", NOW));
            }

            @Override
            public Optional<CaseDetails.Report> report(SupportCase.ReportTarget target) {
                return Optional.empty();
            }
        };
    }

    /** 앱의 사용량 도구와 같은 이름·같은 모양. 누구 것을 물었는지만 남긴다. */
    private static final class RecordingUsage implements AgentTool {
        final List<UUID> askedFor = new java.util.ArrayList<>();

        @Override
        public ToolSpec spec() {
            return new ToolSpec("get_usage", "usage", List.of(), "사용량 보는 중");
        }

        @Override
        public ToolOutput execute(ToolInput input, ToolContext context) {
            askedFor.add(context.principal().userId());
            return new ToolOutput(List.of(), Map.of("used", 18, "limit", 30));
        }
    }
}
