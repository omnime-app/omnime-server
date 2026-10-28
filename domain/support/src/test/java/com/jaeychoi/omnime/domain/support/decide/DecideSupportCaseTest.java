package com.jaeychoi.omnime.domain.support.decide;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.support.CaseDecision;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseProposal;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.ReportAction;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportCases;
import com.jaeychoi.omnime.domain.support.reply.GuardSettings;
import com.jaeychoi.omnime.domain.support.reply.ReplyGuard;
import com.jaeychoi.omnime.domain.support.reply.ReplyTemplates;

/** 버튼 하나 — 누가 눌렀나, 낡은 버튼인가, 두 번 눌렀나, 닫힌 뒤인가, 실행이 실패했나. */
class DecideSupportCaseTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");
    private static final String OPERATOR_REF = "discord-user-1";
    private static final UUID ADMIN = UUID.randomUUID();
    private static final UUID OWNER = UUID.randomUUID();
    private static final String CONFIRM_TEXT = "안녕하세요. Omnime 운영자입니다.\n공감\n답\n감사합니다. 더 좋은 Omnime가 될 수 있도록 노력하겠습니다.";

    private final InMemoryCases cases = new InMemoryCases();
    private final RecordingExecutor executor = new RecordingExecutor();
    private final Map<String, Operator> operators = new ConcurrentHashMap<>(Map.of(
            OPERATOR_REF, new Operator(ADMIN, "지민", true), "viewer", new Operator(UUID.randomUUID(), "보기만", false)));
    private final DecideSupportCase decide = new DecideSupportCase(
            cases,
            ref -> Optional.ofNullable(operators.get(ref)),
            executor,
            new ReplyGuard(new GuardSettings("canary", Set.of(), Set.of()), userId -> Set.of("하늘바다")),
            new ReplyTemplates(),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void confirmSendsTheStoredReplyAndClosesTheInquiry() {
        SupportCase inquiry = cases.put(inquiryCase());

        Decision decision = decide.decide(press(inquiry, CaseDecision.CONFIRM));

        assertThat(decision).isEqualTo(new Decision.Done(CaseState.CONFIRMED));
        assertThat(executor.answers).containsExactly(CONFIRM_TEXT);
        assertThat(cases.find(inquiry.id()).orElseThrow().state()).isEqualTo(CaseState.CONFIRMED);
    }

    @Test
    void anythingPressedAfterTheLastAnswerDoesNothing() {
        SupportCase inquiry = cases.put(inquiryCase());
        decide.decide(press(inquiry, CaseDecision.CONFIRM));

        Decision again = decide.decide(press(cases.find(inquiry.id()).orElseThrow(), CaseDecision.DISMISS));
        Decision note = decide.decide(press(cases.find(inquiry.id()).orElseThrow(), CaseDecision.PROGRESS_NOTE));

        assertThat(again).isInstanceOf(Decision.AlreadyClosed.class);
        assertThat(note).isInstanceOf(Decision.AlreadyClosed.class);
        assertThat(executor.answers).hasSize(1);
        assertThat(executor.progressNotes).isEmpty();
    }

    @Test
    void someoneWhoIsNotALinkedOperatorCannotPressAnything() {
        SupportCase inquiry = cases.put(inquiryCase());

        assertThat(decide.decide(pressAs(inquiry, CaseDecision.CONFIRM, "stranger")))
                .isInstanceOf(Decision.NotAuthorized.class);
        assertThat(decide.decide(pressAs(inquiry, CaseDecision.CONFIRM, "viewer")))
                .isInstanceOf(Decision.NotAuthorized.class);
        assertThat(executor.answers).isEmpty();
    }

    @Test
    void aStaleButtonDoesNotRun() {
        SupportCase inquiry = cases.put(inquiryCase());
        OpsInteraction old = new OpsInteraction(
                inquiry.id(), CaseDecision.CONFIRM, inquiry.version() - 1, OPERATOR_REF, Optional.empty(), false);

        assertThat(decide.decide(old)).isInstanceOf(Decision.NotApplicable.class);
        assertThat(executor.answers).isEmpty();
    }

    @Test
    void aSecondPressWhileTheFirstIsStillRunningDoesNothing() {
        SupportCase inquiry = cases.put(inquiryCase());
        List<Decision> second = new ArrayList<>();
        executor.duringAnswer = () -> second.add(decide.decide(press(inquiry, CaseDecision.CONFIRM)));

        Decision first = decide.decide(press(inquiry, CaseDecision.CONFIRM));

        assertThat(first).isEqualTo(new Decision.Done(CaseState.CONFIRMED));
        assertThat(second).singleElement().isInstanceOf(Decision.NotApplicable.class);
        assertThat(executor.answers).hasSize(1);
    }

    @Test
    void aFailedExecutionLeavesTheCaseAwaitingSoTheSameButtonWorksAgain() {
        SupportCase inquiry = cases.put(inquiryCase());
        executor.failNext = true;

        Decision failed = decide.decide(press(inquiry, CaseDecision.CONFIRM));
        Decision retried = decide.decide(press(inquiry, CaseDecision.CONFIRM));

        assertThat(failed).isInstanceOf(Decision.Failed.class);
        assertThat(retried).isEqualTo(new Decision.Done(CaseState.CONFIRMED));
    }

    @Test
    void anOperatorReplyThatTripsTheGuardNeedsASecondPress() {
        SupportCase inquiry = cases.put(inquiryCase());
        String risky = "하늘바다 님께 전달했습니다.";

        Decision warned = decide.decide(new OpsInteraction(
                inquiry.id(), CaseDecision.REPLY, inquiry.version(), OPERATOR_REF, Optional.of(risky), false));
        Decision forced = decide.decide(new OpsInteraction(
                inquiry.id(), CaseDecision.REPLY, inquiry.version(), OPERATOR_REF, Optional.of(risky), true));

        assertThat(warned).isInstanceOf(Decision.GuardWarning.class);
        assertThat(forced).isEqualTo(new Decision.Done(CaseState.CONFIRMED));
        assertThat(executor.answers).containsExactly(risky);
    }

    @Test
    void aReporterNeverReceivesFreeText() {
        SupportCase report = cases.put(reportCase());

        Decision decision = decide.decide(new OpsInteraction(
                report.id(), CaseDecision.REPLY, report.version(), OPERATOR_REF, Optional.of("직접 쓴 말"), false));

        assertThat(decision).isInstanceOf(Decision.NotApplicable.class);
        assertThat(executor.reports).isEmpty();
    }

    @Test
    void confirmingAReportRunsTheStoredActionWithTheTemplatedMessage() {
        SupportCase report = cases.put(reportCase());

        decide.decide(press(report, CaseDecision.CONFIRM));

        assertThat(executor.reports).containsExactly(ReportAction.HIDE_TEAM);
        assertThat(executor.reporterMessages.getFirst())
                .isEqualTo(new ReplyTemplates().reporterOnConfirm(ReportAction.HIDE_TEAM));
    }

    @Test
    void progressNotesStopAtTheLimitAndKeepTheCaseOpen() {
        SupportCase inquiry = cases.put(inquiryCase());

        for (int sent = 0; sent < DecideSupportCase.MAX_PROGRESS_NOTES; sent++) {
            assertThat(decide.decide(press(inquiry, CaseDecision.PROGRESS_NOTE)))
                    .isEqualTo(new Decision.Done(CaseState.AWAITING));
        }
        Decision over = decide.decide(press(inquiry, CaseDecision.PROGRESS_NOTE));

        assertThat(over).isEqualTo(new Decision.ProgressLimitReached(DecideSupportCase.MAX_PROGRESS_NOTES));
        assertThat(executor.progressNotes).hasSize(DecideSupportCase.MAX_PROGRESS_NOTES);
        assertThat(executor.answers).isEmpty();
    }

    @Test
    void investigateSendsNothingToTheUser() {
        SupportCase inquiry = cases.put(inquiryCase());

        Decision decision = decide.decide(press(inquiry, CaseDecision.INVESTIGATE));

        assertThat(decision).isEqualTo(new Decision.Done(CaseState.INVESTIGATING));
        assertThat(executor.answers).isEmpty();
        assertThat(executor.progressNotes).isEmpty();
    }

    private OpsInteraction press(SupportCase supportCase, CaseDecision decision) {
        return pressAs(supportCase, decision, OPERATOR_REF);
    }

    private OpsInteraction pressAs(SupportCase supportCase, CaseDecision decision, String who) {
        return new OpsInteraction(supportCase.id(), decision, supportCase.version(), who, Optional.empty(), false);
    }

    private static SupportCase inquiryCase() {
        return new SupportCase(
                UUID.randomUUID(),
                CaseKind.INQUIRY,
                Optional.of(UUID.randomUUID()),
                Optional.empty(),
                OWNER,
                CaseState.AWAITING,
                1,
                CaseTopic.BUG,
                Optional.of("연동이 끊김"),
                Optional.of(new CaseProposal.SendReply()),
                Optional.of(CONFIRM_TEXT),
                Optional.empty(),
                0,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                NOW);
    }

    private static SupportCase reportCase() {
        return new SupportCase(
                UUID.randomUUID(),
                CaseKind.REPORT,
                Optional.empty(),
                Optional.of(new SupportCase.ReportTarget("TEAM", UUID.randomUUID())),
                OWNER,
                CaseState.AWAITING,
                1,
                CaseTopic.REPORT,
                Optional.empty(),
                Optional.of(new CaseProposal.Resolve(ReportAction.HIDE_TEAM, Optional.empty())),
                Optional.empty(),
                Optional.empty(),
                0,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                NOW);
    }

    /** 조건부 쓰기를 흉내 낸다. */
    private static final class InMemoryCases implements SupportCases {
        private final Map<UUID, SupportCase> rows = new ConcurrentHashMap<>();

        SupportCase put(SupportCase supportCase) {
            rows.put(supportCase.id(), supportCase);
            return supportCase;
        }

        @Override
        public Optional<SupportCase> find(UUID id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public synchronized boolean transition(UUID id, CaseState from, int expectedVersion, CaseState to) {
            SupportCase row = rows.get(id);
            if (row == null || row.state() != from || row.version() != expectedVersion) {
                return false;
            }
            rows.put(id, with(row, to, row.version() + 1, row.progressNotes()));
            return true;
        }

        @Override
        public synchronized boolean close(UUID id, CaseState to, CaseDecision decision, UUID operatorId, Instant at) {
            SupportCase row = rows.get(id);
            if (row == null || row.state() != CaseState.DECIDING) {
                return false;
            }
            rows.put(
                    id,
                    new SupportCase(
                            row.id(),
                            row.kind(),
                            row.inquiryId(),
                            row.target(),
                            row.ownerId(),
                            to,
                            row.version(),
                            row.topic(),
                            row.opsReason(),
                            row.proposal(),
                            row.replyOnConfirm(),
                            row.replyOnDismiss(),
                            row.progressNotes(),
                            Optional.of(operatorId),
                            Optional.of(decision),
                            Optional.of(at),
                            row.createdAt()));
            return true;
        }

        @Override
        public synchronized boolean revertToAwaiting(UUID id) {
            SupportCase row = rows.get(id);
            if (row == null || row.state() != CaseState.DECIDING) {
                return false;
            }
            rows.put(id, with(row, CaseState.AWAITING, row.version() - 1, row.progressNotes()));
            return true;
        }

        @Override
        public synchronized boolean recordProgressNote(UUID caseId, String body, UUID operatorId, Instant at, int max) {
            SupportCase row = rows.get(caseId);
            if (row == null || !row.state().acceptsProgressNote() || row.progressNotes() >= max) {
                return false;
            }
            rows.put(caseId, with(row, row.state(), row.version(), row.progressNotes() + 1));
            return true;
        }

        private static SupportCase with(SupportCase row, CaseState state, int version, int notes) {
            return new SupportCase(
                    row.id(),
                    row.kind(),
                    row.inquiryId(),
                    row.target(),
                    row.ownerId(),
                    state,
                    version,
                    row.topic(),
                    row.opsReason(),
                    row.proposal(),
                    row.replyOnConfirm(),
                    row.replyOnDismiss(),
                    notes,
                    row.decidedBy(),
                    row.decision(),
                    row.decidedAt(),
                    row.createdAt());
        }
    }

    private static final class RecordingExecutor implements CaseExecutor {
        final List<String> answers = new ArrayList<>();
        final List<ReportAction> reports = new ArrayList<>();
        final List<String> reporterMessages = new ArrayList<>();
        final List<String> progressNotes = new ArrayList<>();
        boolean failNext;
        /** 첫 누름의 실행 도중에 두 번째 누름이 들어온 순간을 만든다. */
        Runnable duringAnswer = () -> {};

        @Override
        public void answerInquiry(SupportCase supportCase, Operator operator, String text) {
            if (failNext) {
                failNext = false;
                throw new IllegalStateException("push gateway is down");
            }
            Runnable hook = duringAnswer;
            duringAnswer = () -> {};
            hook.run();
            answers.add(text);
        }

        @Override
        public void resolveReport(
                SupportCase supportCase,
                Operator operator,
                ReportAction action,
                Optional<Integer> suspendDays,
                String reporterMessage) {
            reports.add(action);
            reporterMessages.add(reporterMessage);
        }

        @Override
        public void sendProgressNote(SupportCase supportCase, String text) {
            progressNotes.add(text);
        }
    }
}
