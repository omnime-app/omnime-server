package com.jaeychoi.omnime.domain.support.triage;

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
import com.jaeychoi.omnime.domain.support.CaseProposal;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.InMemorySupportCases;
import com.jaeychoi.omnime.domain.support.ReportAction;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.decide.CaseExecutor;
import com.jaeychoi.omnime.domain.support.decide.Operator;
import com.jaeychoi.omnime.domain.support.reply.GuardSettings;
import com.jaeychoi.omnime.domain.support.reply.ReplyFrame;
import com.jaeychoi.omnime.domain.support.reply.ReplyGuard;
import com.jaeychoi.omnime.domain.support.reply.ReplyTemplates;

/**
 * 모델이 무엇을 내든 정해진 규칙은 코드가 정한다 — 결제·계정은 자동 답 없음, 낮은 확신은 사람에게, 걸린 초안은 버림, 다른 회원 정보는
 * 정해진 말로만, 판단 실패는 정해진 말로 사람에게, 신고 추천은 다듬어서.
 */
class TriageSupportCaseTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");
    private static final UUID OWNER = UUID.randomUUID();

    private final InMemorySupportCases cases = new InMemorySupportCases();
    private final ScriptedTriager triager = new ScriptedTriager();
    private final List<String> autoAnswers = new ArrayList<>();
    private final ReplyTemplates templates = new ReplyTemplates();
    private final TriageSettings settings = new TriageSettings(true, 85, 3, Duration.ofMinutes(3));
    private final TriageSupportCase triage = new TriageSupportCase(
            cases,
            triager,
            new AutoReplyPolicy(settings),
            new CaseExecutor() {
                @Override
                public void answerInquiry(SupportCase supportCase, Operator operator, String text) {}

                @Override
                public void resolveReport(
                        SupportCase supportCase,
                        Operator operator,
                        ReportAction action,
                        Optional<Integer> suspendDays) {}

                @Override
                public void answerAutomatically(SupportCase supportCase, String text) {
                    autoAnswers.add(text);
                }

                @Override
                public void sendProgressNote(SupportCase supportCase, String text) {}
            },
            new ReplyGuard(new GuardSettings("canary", Set.of("OpenAI"), Set.of()), userId -> Set.of("하늘바다")),
            templates,
            settings,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void answersAConfidentHowToRightAwayAndCloses() {
        SupportCase opened = cases.put(inquiry(CaseTopic.UNKNOWN));
        triager.inquiry = Optional.of(new InquiryTriage(
                CaseTopic.HOW_TO,
                95,
                "화면 길 질문",
                "찾느라 번거로우셨을 것 같습니다.",
                "모임 화면 오른쪽 위 ··· › 초대하기를 누르시면 됩니다.",
                "더 쉽게 쓰실 수 있는"));

        triage.runBatch(5);

        assertThat(autoAnswers)
                .singleElement()
                .asString()
                .startsWith(ReplyFrame.HELLO)
                .contains("초대하기");
        assertThat(cases.find(opened.id()).orElseThrow().state()).isEqualTo(CaseState.AUTO_REPLIED);
    }

    @Test
    void neverAnswersPaymentOrAccountByItselfWhateverTheModelSays() {
        SupportCase opened = cases.put(inquiry(CaseTopic.PAYMENT));
        triager.inquiry =
                Optional.of(new InquiryTriage(CaseTopic.HOW_TO, 99, "", "불편하셨을 것 같습니다.", "환불은 설정에서 됩니다.", "더 편한"));

        triage.runBatch(5);

        assertThat(autoAnswers).isEmpty();
        SupportCase after = cases.find(opened.id()).orElseThrow();
        assertThat(after.state()).isEqualTo(CaseState.AWAITING);
        assertThat(after.proposal()).contains(new CaseProposal.SendReply());
        assertThat(after.replyOnConfirm()).isPresent();
    }

    @Test
    void sendsALowConfidenceAnswerToAPersonAsADraft() {
        SupportCase opened = cases.put(inquiry(CaseTopic.UNKNOWN));
        triager.inquiry = Optional.of(
                new InquiryTriage(CaseTopic.MY_STATUS, 60, "", "궁금하셨을 것 같습니다.", "이번 달 남은 횟수는 12번입니다.", "더 쉽게 쓰실 수 있는"));

        triage.runBatch(5);

        assertThat(autoAnswers).isEmpty();
        assertThat(cases.find(opened.id()).orElseThrow().replyOnConfirm()).isPresent();
    }

    @Test
    void dropsADraftThatTripsTheGuardOrBreaksTheFrame() {
        SupportCase leaking = cases.put(inquiry(CaseTopic.UNKNOWN));
        triager.inquiry =
                Optional.of(new InquiryTriage(CaseTopic.HOW_TO, 99, "", "불편하셨을 것 같습니다.", "하늘바다 님이 만든 일정입니다.", "더 좋은"));
        triage.runBatch(5);

        SupportCase asking = cases.put(inquiry(CaseTopic.UNKNOWN));
        triager.inquiry = Optional.of(new InquiryTriage(CaseTopic.HOW_TO, 99, "", "불편하셨죠?", "다른 기기에서도 그런가요?", "더 좋은"));
        triage.runBatch(5);

        assertThat(autoAnswers).isEmpty();
        for (SupportCase opened : List.of(leaking, asking)) {
            SupportCase after = cases.find(opened.id()).orElseThrow();
            assertThat(after.state()).isEqualTo(CaseState.AWAITING);
            assertThat(after.replyOnConfirm()).isEmpty();
            assertThat(after.replyOnDismiss()).isPresent();
        }
    }

    @Test
    void answersARequestForAnotherMembersDataOnlyWithTheFixedWords() {
        SupportCase opened = cases.put(inquiry(CaseTopic.UNKNOWN));
        triager.inquiry = Optional.of(
                new InquiryTriage(CaseTopic.OTHERS_DATA, 99, "남의 번호 요청", "답답하셨을 것 같습니다.", "그분 번호는 비밀입니다.", "더 좋은"));

        triage.runBatch(5);

        SupportCase after = cases.find(opened.id()).orElseThrow();
        assertThat(autoAnswers).isEmpty();
        assertThat(after.replyOnConfirm()).contains(templates.othersData());
        assertThat(after.replyOnDismiss()).contains(templates.othersData());
    }

    @Test
    void handsACaseItCouldNotJudgeToAPersonWithTheFixedWords() {
        SupportCase opened = cases.put(inquiry(CaseTopic.BUG));
        triager.inquiry = Optional.empty();

        triage.runBatch(5);

        SupportCase after = cases.find(opened.id()).orElseThrow();
        assertThat(after.state()).isEqualTo(CaseState.AWAITING);
        assertThat(after.replyOnDismiss()).contains(templates.dismiss(CaseTopic.BUG));
        assertThat(after.opsReason())
                .hasValueSatisfying(reason -> assertThat(reason).contains("판단하지 못했어요"));
    }

    @Test
    void tidiesAReportRecommendation() {
        SupportCase user = cases.put(report("USER"));
        triager.report = Optional.of(new ReportTriage(ReportAction.HIDE_TEAM, Optional.empty(), "모임이 없는 대상"));
        triage.runBatch(5);
        assertThat(cases.find(user.id()).orElseThrow().proposal()).isEmpty();

        SupportCase team = cases.put(report("TEAM"));
        triager.report = Optional.of(new ReportTriage(ReportAction.SUSPEND_USER, Optional.of(10), "반복 광고"));
        triage.runBatch(5);
        assertThat(cases.find(team.id()).orElseThrow().proposal())
                .contains(new CaseProposal.Resolve(ReportAction.SUSPEND_USER, Optional.of(7)));
    }

    private static SupportCase inquiry(CaseTopic userPicked) {
        return new SupportCase(
                UUID.randomUUID(),
                CaseKind.INQUIRY,
                Optional.of(UUID.randomUUID()),
                Optional.empty(),
                OWNER,
                CaseState.TRIAGING,
                0,
                userPicked,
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

    private static SupportCase report(String type) {
        return new SupportCase(
                UUID.randomUUID(),
                CaseKind.REPORT,
                Optional.empty(),
                Optional.of(new SupportCase.ReportTarget(type, UUID.randomUUID())),
                OWNER,
                CaseState.TRIAGING,
                0,
                CaseTopic.REPORT,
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

    private static final class ScriptedTriager implements CaseTriager {
        Optional<InquiryTriage> inquiry = Optional.empty();
        Optional<ReportTriage> report = Optional.empty();

        @Override
        public Optional<InquiryTriage> triageInquiry(SupportCase supportCase) {
            return inquiry;
        }

        @Override
        public Optional<ReportTriage> triageReport(SupportCase supportCase) {
            return report;
        }
    }
}
