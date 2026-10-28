package com.jaeychoi.omnime.domain.support.investigate;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.InMemorySupportCases;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportSettings;
import com.jaeychoi.omnime.domain.support.ops.CaseDetails;
import com.jaeychoi.omnime.domain.support.ops.CaseViews;
import com.jaeychoi.omnime.domain.support.ops.OpsCaseView;
import com.jaeychoi.omnime.domain.support.ops.OpsChannel;
import com.jaeychoi.omnime.domain.support.ops.PostSupportCase;
import com.jaeychoi.omnime.domain.support.reply.GuardSettings;
import com.jaeychoi.omnime.domain.support.reply.ReplyGuard;
import com.jaeychoi.omnime.domain.support.reply.ReplyTemplates;

/**
 * 조사 결과는 운영자에게만(스레드) 가고, 사용자에게 가는 [확인] 말은 근거가 받친 안내 코드값의 정해진 문장으로만 바뀐다. 조사 동안 사용자에게는
 * 아무것도 가지 않고, 실패해도 건은 기다림으로 돌아온다.
 */
class InvestigateSupportCaseTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");

    private final InMemorySupportCases cases = new InMemorySupportCases();
    private final RecordingChannel channel = new RecordingChannel();
    private final ReplyTemplates templates = new ReplyTemplates();
    private Optional<SubmittedInvestigation> next = Optional.empty();
    private final CaseViews views = new CaseViews(new SupportSettings(true, 10, true, true));
    private final InvestigateSupportCase investigate = new InvestigateSupportCase(
            cases,
            supportCase -> next,
            new EvidenceCheck(),
            templates,
            new ReplyGuard(new GuardSettings("", Set.of(), Set.of()), userId -> Set.of()),
            views,
            channel,
            new PostSupportCase(cases, new NoDetails(), views, channel, Clock.fixed(NOW, ZoneOffset.UTC)),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void postsTheFindingsToTheThreadAndSwapsInOnlyTheGuidedSentence() {
        SupportCase opened = investigating();
        List<Evidence> ledger =
                List.of(new Evidence("e1", "connections", Optional.empty(), "calendar NEEDS_RECONNECT since 09:14"));
        next = Optional.of(new SubmittedInvestigation(
                List.of("[e1] 09:14부터 캘린더 연결이 끊겨 있다"),
                List.of(),
                UserGuidance.RECONNECT_CALENDAR,
                List.of("e1"),
                ledger));

        investigate.runBatch(5, Duration.ofMinutes(5));

        SupportCase after = cases.find(opened.id()).orElseThrow();
        assertThat(after.state()).isEqualTo(CaseState.AWAITING);
        assertThat(after.version()).isEqualTo(opened.version() + 1);
        assertThat(after.replyOnConfirm()).contains(templates.guidance(UserGuidance.RECONNECT_CALENDAR));
        assertThat(after.replyOnConfirm().orElseThrow()).doesNotContain("09:14").doesNotContain("NEEDS_RECONNECT");
        assertThat(channel.threads).singleElement().satisfies(view -> {
            assertThat(view.body()).contains("[e1] 09:14부터 캘린더 연결이 끊겨 있다");
            assertThat(view.buttons()).isEmpty();
        });
    }

    @Test
    void anInconclusiveInvestigationLeavesTheRepliesAsTheyWere() {
        SupportCase opened = investigating();
        next = Optional.of(new SubmittedInvestigation(
                List.of("아마 네트워크 문제일 것이다"), List.of("기록이 없다"), UserGuidance.UPDATE_APP, List.of(), List.of()));

        investigate.runBatch(5, Duration.ofMinutes(5));

        SupportCase after = cases.find(opened.id()).orElseThrow();
        assertThat(after.replyOnConfirm()).isEqualTo(opened.replyOnConfirm());
        assertThat(channel.threads.getFirst().title()).contains("근거가 모자라");
    }

    @Test
    void aFailedInvestigationStillReturnsTheCaseToAPerson() {
        SupportCase opened = investigating();
        next = Optional.empty();

        investigate.runBatch(5, Duration.ofMinutes(5));

        assertThat(cases.find(opened.id()).orElseThrow().state()).isEqualTo(CaseState.AWAITING);
    }

    private SupportCase investigating() {
        SupportCase supportCase = cases.put(new SupportCase(
                UUID.randomUUID(),
                CaseKind.INQUIRY,
                Optional.of(UUID.randomUUID()),
                Optional.empty(),
                UUID.randomUUID(),
                CaseState.INVESTIGATING,
                3,
                CaseTopic.BUG,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.of(templates.dismiss(CaseTopic.BUG)),
                0,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                NOW));
        cases.recordOpsMessage(supportCase.id(), "1:2");
        return supportCase;
    }

    private static final class RecordingChannel implements OpsChannel {
        final List<OpsCaseView> threads = new ArrayList<>();

        @Override
        public Optional<String> post(CaseKind kind, OpsCaseView view) {
            return Optional.empty();
        }

        @Override
        public void update(String messageRef, OpsCaseView view) {}

        @Override
        public void thread(String messageRef, OpsCaseView view) {
            threads.add(view);
        }
    }

    private static final class NoDetails implements CaseDetails {
        @Override
        public Optional<CaseDetails.Inquiry> inquiry(UUID inquiryId) {
            return Optional.empty();
        }

        @Override
        public Optional<CaseDetails.Report> report(SupportCase.ReportTarget target) {
            return Optional.empty();
        }
    }
}
