package com.jaeychoi.omnime.domain.support.intake;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.InMemorySupportCases;
import com.jaeychoi.omnime.domain.support.SupportSettings;
import com.jaeychoi.omnime.domain.support.reply.ReplyTemplates;

/** 접수에서 건을 연다 — 스위치, 하루 상한, 같은 대상 신고 묶기, 사용자가 고른 종류. */
class OpenSupportCaseTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");
    private static final UUID USER = UUID.randomUUID();

    private final InMemorySupportCases cases = new InMemorySupportCases();
    private final OpenSupportCase open =
            new OpenSupportCase(cases, new SupportSettings(true, 2, true, false), new ReplyTemplates());

    @Test
    void doesNothingWhileSwitchedOff() {
        OpenSupportCase off =
                new OpenSupportCase(cases, new SupportSettings(false, 2, true, false), new ReplyTemplates());

        assertThat(off.forInquiry(inquiry(NOW, "BUG"))).isEmpty();
        assertThat(off.forReport(report("TEAM", UUID.randomUUID()))).isEmpty();
        assertThat(cases.all()).isEmpty();
    }

    @Test
    void opensAnInquiryForTriageWithTheTopicTheUserPicked() {
        assertThat(open.forInquiry(inquiry(NOW, "PAYMENT")).orElseThrow()).satisfies(opened -> {
            assertThat(opened.state()).isEqualTo(CaseState.TRIAGING);
            assertThat(opened.topic()).isEqualTo(CaseTopic.PAYMENT);
            assertThat(opened.version()).isZero();
        });
        assertThat(open.forInquiry(inquiry(NOW, "SCHEDULE")).orElseThrow().topic())
                .isEqualTo(CaseTopic.UNKNOWN);
    }

    @Test
    void sendsInquiriesOverTheDailyLimitStraightToAPerson() {
        open.forInquiry(inquiry(NOW, "BUG"));
        open.forInquiry(inquiry(NOW.plusSeconds(60), "BUG"));

        assertThat(open.forInquiry(inquiry(NOW.plusSeconds(120), "BUG"))
                        .orElseThrow()
                        .state())
                .isEqualTo(CaseState.AWAITING);
        assertThat(open.forInquiry(inquiry(NOW.plus(Duration.ofDays(1)).plusSeconds(61), "BUG"))
                        .orElseThrow()
                        .state())
                .isEqualTo(CaseState.TRIAGING);
    }

    @Test
    void gathersReportsOnTheSameTargetIntoOneCase() {
        UUID team = UUID.randomUUID();

        assertThat(open.forReport(report("TEAM", team))).isPresent();
        assertThat(open.forReport(report("TEAM", team))).isEmpty();
        assertThat(open.forReport(report("TEAM", UUID.randomUUID()))).isPresent();
        assertThat(cases.all()).hasSize(2);
    }

    @Test
    void withoutTriageEveryCaseGoesStraightToAPersonWithTheTemplatedDismissal() {
        OpenSupportCase noTriage =
                new OpenSupportCase(cases, new SupportSettings(true, 2, false, false), new ReplyTemplates());

        assertThat(noTriage.forInquiry(inquiry(NOW, "BUG")).orElseThrow())
                .satisfies(opened -> assertThat(opened.state()).isEqualTo(CaseState.AWAITING))
                .satisfies(opened ->
                        assertThat(opened.replyOnDismiss()).contains(new ReplyTemplates().dismiss(CaseTopic.BUG)));
        assertThat(noTriage.forReport(report("TEAM", UUID.randomUUID()))
                        .orElseThrow()
                        .state())
                .isEqualTo(CaseState.AWAITING);
    }

    private static NewInquiry inquiry(Instant at, String category) {
        return new NewInquiry(UUID.randomUUID(), USER, category, at);
    }

    private static NewReport report(String type, UUID target) {
        return new NewReport(type, target, UUID.randomUUID(), NOW);
    }
}
