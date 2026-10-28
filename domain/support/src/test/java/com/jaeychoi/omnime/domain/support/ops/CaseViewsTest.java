package com.jaeychoi.omnime.domain.support.ops;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.support.CaseDecision;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseProposal;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.ReportAction;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportSettings;

/** 운영 채널에 보일 모양 — 가린 글, 별칭, 지금 누를 수 있는 버튼만. */
class CaseViewsTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");
    private static final UUID OWNER = UUID.fromString("7f3a2c10-0000-7000-8000-000000000001");

    private final CaseViews views = new CaseViews(new SupportSettings(true, 10, false, false));

    @Test
    void showsAnInquiryMaskedWithItsDraftsAndButtons() {
        SupportCase inquiry = inquiry(CaseState.AWAITING, Optional.of("확인 말"), Optional.of("무시 말"));

        OpsCaseView view = views.of(
                inquiry,
                Optional.of(new CaseDetails.Inquiry("동기화가 멈춰요", "연락은 me@example.com 으로 주세요", "BUG", NOW)),
                Optional.empty());

        assertThat(view.body()).contains("[이메일]").doesNotContain("me@example.com");
        assertThat(view.fields()).anyMatch(field -> field.value().equals("u-7f3a2c"));
        assertThat(view.drafts()).extracting(OpsCaseView.Draft::text).containsExactly("확인 말", "무시 말");
        assertThat(view.buttons()).extracting(OpsCaseView.Button::label).containsExactly("확인", "무시", "답변", "중간 안내");
    }

    @Test
    void leavesOutConfirmWithoutAStoredReplyAndInvestigateWithoutAnInvestigator() {
        OpsCaseView view = views.of(
                inquiry(CaseState.AWAITING, Optional.empty(), Optional.of("무시 말")), Optional.empty(), Optional.empty());

        assertThat(view.buttons()).extracting(OpsCaseView.Button::label).containsExactly("무시", "답변", "중간 안내");
    }

    @Test
    void neverOffersAFreeTextReplyToAReporter() {
        SupportCase report = new SupportCase(
                UUID.randomUUID(),
                CaseKind.REPORT,
                Optional.empty(),
                Optional.of(new SupportCase.ReportTarget("TEAM", UUID.randomUUID())),
                OWNER,
                CaseState.AWAITING,
                2,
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

        OpsCaseView view =
                views.of(report, Optional.empty(), Optional.of(new CaseDetails.Report(Map.of("SPAM", 3L), 3, NOW)));

        assertThat(view.buttons())
                .extracting(OpsCaseView.Button::label)
                .containsExactly("확인 · 모임 숨김", "무시(문제 없음)", "중간 안내");
        assertThat(view.buttons()).extracting(OpsCaseView.Button::id).allMatch(id -> id.endsWith(":2"));
    }

    @Test
    void aClosedCaseHasNoButtonsAndNoDrafts() {
        SupportCase closed = new SupportCase(
                UUID.randomUUID(),
                CaseKind.INQUIRY,
                Optional.of(UUID.randomUUID()),
                Optional.empty(),
                OWNER,
                CaseState.CONFIRMED,
                3,
                CaseTopic.BUG,
                Optional.empty(),
                Optional.empty(),
                Optional.of("확인 말"),
                Optional.empty(),
                0,
                Optional.of(UUID.randomUUID()),
                Optional.of(CaseDecision.CONFIRM),
                Optional.of(NOW),
                NOW);

        OpsCaseView view = views.of(closed, Optional.empty(), Optional.empty());

        assertThat(view.buttons()).isEmpty();
        assertThat(view.drafts()).isEmpty();
        assertThat(view.title()).startsWith("✓ 확인함");
        assertThat(view.tone()).isEqualTo(OpsCaseView.Tone.DONE);
    }

    private static SupportCase inquiry(CaseState state, Optional<String> confirm, Optional<String> dismiss) {
        return new SupportCase(
                UUID.randomUUID(),
                CaseKind.INQUIRY,
                Optional.of(UUID.randomUUID()),
                Optional.empty(),
                OWNER,
                state,
                1,
                CaseTopic.BUG,
                Optional.empty(),
                confirm.isPresent() ? Optional.of(new CaseProposal.SendReply()) : Optional.empty(),
                confirm,
                dismiss,
                0,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                NOW);
    }
}
