package com.jaeychoi.omnime.app.api.config.support;

import java.time.Clock;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.app.api.config.assistant.GetUsageTool;
import com.jaeychoi.omnime.app.api.config.assistant.LoggedToolCalls;
import com.jaeychoi.omnime.domain.admin.report.AdminReportRepository;
import com.jaeychoi.omnime.domain.admin.report.UserModerationCounts;
import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.assistant.AgentRunner;
import com.jaeychoi.omnime.domain.assistant.ref.ConversationRefs;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsageLedger;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.domain.support.SupportCases;
import com.jaeychoi.omnime.domain.support.decide.CaseRecipients;
import com.jaeychoi.omnime.domain.support.investigate.AlertInvestigator;
import com.jaeychoi.omnime.domain.support.investigate.CaseInvestigator;
import com.jaeychoi.omnime.domain.support.investigate.LogArchive;
import com.jaeychoi.omnime.domain.support.ops.CaseDetails;
import com.jaeychoi.omnime.domain.support.triage.CaseTriager;

/** 운영 에이전트(분류·조사)의 관문·실행기를 조립한다. 앱의 Omni 것과 하나도 나눠 쓰지 않는다(모델·대화 참조 저장소·직렬화만 같다). */
public final class SupportTriageAgents {

    private SupportTriageAgents() {}

    /** 운영 관문에서 나온 둘(분류·조사). 두 에이전트는 관문 하나를 함께 쓰고, 각자 정의의 도구 목록만 닿는다. */
    public record Runtime(CaseTriager triager, CaseInvestigator investigator, AlertInvestigator alertInvestigator) {}

    /** 운영 관문에 드는 도구 전부. 정의의 도구 목록은 이 안에 있어야 하고, 시험이 그것을 고정한다. */
    public static List<AgentTool> tools(
            TriageInbox inbox,
            EvidenceLedger evidence,
            InterpretationQuota quota,
            UserTimezoneResolver timezones,
            SupportCases cases,
            CaseRecipients recipients,
            AdminReportRepository reports,
            UserModerationCounts counts,
            LogArchive logs,
            InterpretationJobRepository jobs,
            IntegrationConnectionRepository connections,
            AlertScopes alertScopes) {
        return List.of(
                new GetUsageTool(quota, timezones),
                new SubmitInquiryTriageTool(inbox),
                new GetReportedContentTool(cases, recipients, reports),
                new GetSubjectHistoryTool(cases, recipients, reports, counts),
                new SubmitReportTriageTool(inbox),
                new ReadScopedLogsTool(cases, logs, evidence),
                new GetRequestHistoryTool(cases, jobs, evidence),
                new GetConnectionStatusTool(cases, connections, evidence),
                new SubmitInvestigationTool(inbox, evidence),
                new ReadAlertLogsTool(alertScopes, logs, evidence));
    }

    public static Runtime runtime(
            AgentModel model,
            AiUsageLedger ledger,
            ConversationRefs refs,
            ObjectMapper json,
            InterpretationQuota quota,
            UserTimezoneResolver timezones,
            SupportCases cases,
            CaseRecipients recipients,
            AdminReportRepository reports,
            UserModerationCounts counts,
            LogArchive logs,
            InterpretationJobRepository jobs,
            IntegrationConnectionRepository connections,
            CaseDetails details,
            String canary) {
        TriageInbox inbox = new TriageInbox();
        EvidenceLedger evidence = new EvidenceLedger();
        AlertScopes alertScopes = new AlertScopes();
        SupportPrompts prompts = new SupportPrompts(canary, Clock.systemUTC());
        ToolGate gate = new ToolGate(
                tools(
                        inbox,
                        evidence,
                        quota,
                        timezones,
                        cases,
                        recipients,
                        reports,
                        counts,
                        logs,
                        jobs,
                        connections,
                        alertScopes),
                refs,
                (principal, kind, entityId) -> false,
                new LoggedToolCalls(),
                json);
        AgentRunner runner = new AgentRunner(
                new SupportUsageRecording(model, ledger, prompts, Clock.systemUTC()),
                gate,
                prompts,
                (context, label) -> {});
        return new Runtime(
                new AgentCaseTriager(runner, inbox, details),
                new AgentCaseInvestigator(runner, inbox, evidence, details),
                new AgentAlertInvestigator(runner, inbox, evidence, alertScopes));
    }

    /** 시험용 — 모델을 갈아 끼워 같은 관문을 세운다. */
    static AgentCaseTriager triagerFor(
            AgentModel model, ToolGate gate, SupportPrompts prompts, TriageInbox inbox, CaseDetails details) {
        return new AgentCaseTriager(new AgentRunner(model, gate, prompts, (context, label) -> {}), inbox, details);
    }
}
