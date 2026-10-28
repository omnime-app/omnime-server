package com.jaeychoi.omnime.infrastructure.persistence.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.support.CaseDecision;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** 건 표 — 한 문의에 건 하나, 같은 대상의 열린 신고 건 하나, 조건부 상태 바꾸기, 중간 안내 상한. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcSupportCasesTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcSupportCases cases;
    private UUID user;
    private UUID inquiry;

    @BeforeEach
    void setUp() {
        cases = new JdbcSupportCases(new NamedParameterJdbcTemplate(jdbc));
        user = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", user, "t" + user);
        inquiry = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO inquiries (id, user_id, category, title, content) VALUES (?, ?, 'BUG', '제목', '내용')",
                inquiry,
                user);
    }

    @Test
    void opensOneCasePerInquiryAndReadsItBack() {
        SupportCase opened = inquiryCase(CaseState.TRIAGING);

        assertThat(cases.open(opened)).isTrue();
        assertThat(cases.open(inquiryCase(CaseState.TRIAGING))).isFalse();
        assertThat(cases.find(opened.id())).contains(opened);
        assertThat(cases.inquiriesOpenedSince(user, NOW.minusSeconds(60))).isEqualTo(1);
    }

    @Test
    void keepsOneOpenReportCasePerTargetButAllowsANewOneAfterItCloses() {
        UUID team = UUID.randomUUID();
        SupportCase first = reportCase(team);
        assertThat(cases.open(first)).isTrue();
        assertThat(cases.open(reportCase(team))).isFalse();
        assertThat(cases.findOpenReport(new SupportCase.ReportTarget("TEAM", team)))
                .map(SupportCase::id)
                .contains(first.id());

        cases.transition(first.id(), CaseState.TRIAGING, 0, CaseState.AWAITING);
        cases.transition(first.id(), CaseState.AWAITING, 1, CaseState.DECIDING);
        cases.close(first.id(), CaseState.DISMISSED, CaseDecision.DISMISS, UUID.randomUUID(), NOW);

        assertThat(cases.findOpenReport(new SupportCase.ReportTarget("TEAM", team)))
                .isEmpty();
        assertThat(cases.open(reportCase(team))).isTrue();
    }

    @Test
    void movesOnlyFromTheExpectedStateAndVersion() {
        SupportCase opened = inquiryCase(CaseState.AWAITING);
        cases.open(opened);

        assertThat(cases.transition(opened.id(), CaseState.AWAITING, 7, CaseState.DECIDING))
                .isFalse();
        assertThat(cases.transition(opened.id(), CaseState.AWAITING, 0, CaseState.DECIDING))
                .isTrue();
        assertThat(cases.transition(opened.id(), CaseState.AWAITING, 0, CaseState.DECIDING))
                .isFalse();

        assertThat(cases.revertToAwaiting(opened.id())).isTrue();
        assertThat(cases.find(opened.id()).orElseThrow())
                .satisfies(row -> assertThat(row.state()).isEqualTo(CaseState.AWAITING))
                .satisfies(row -> assertThat(row.version()).isZero());

        cases.transition(opened.id(), CaseState.AWAITING, 0, CaseState.DECIDING);
        UUID admin = UUID.randomUUID();
        assertThat(cases.close(opened.id(), CaseState.CONFIRMED, CaseDecision.CONFIRM, admin, NOW))
                .isTrue();
        assertThat(cases.close(opened.id(), CaseState.CONFIRMED, CaseDecision.CONFIRM, admin, NOW))
                .isFalse();
        assertThat(cases.find(opened.id()).orElseThrow().decidedBy()).contains(admin);
    }

    @Test
    void stopsProgressNotesAtTheLimitAndAfterTheCaseCloses() {
        SupportCase opened = inquiryCase(CaseState.AWAITING);
        cases.open(opened);
        UUID admin = UUID.randomUUID();

        assertThat(cases.recordProgressNote(opened.id(), "확인하고 있습니다", admin, NOW, 2))
                .isTrue();
        assertThat(cases.recordProgressNote(opened.id(), "확인하고 있습니다", admin, NOW, 2))
                .isTrue();
        assertThat(cases.recordProgressNote(opened.id(), "확인하고 있습니다", admin, NOW, 2))
                .isFalse();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM support_progress_notes WHERE case_id = ?", Integer.class, opened.id()))
                .isEqualTo(2);

        cases.transition(opened.id(), CaseState.AWAITING, 0, CaseState.DECIDING);
        cases.close(opened.id(), CaseState.CONFIRMED, CaseDecision.CONFIRM, admin, NOW);
        assertThat(cases.recordProgressNote(opened.id(), "확인하고 있습니다", admin, NOW, 9))
                .isFalse();
    }

    @Test
    void goesAwayWithTheUser() {
        SupportCase opened = inquiryCase(CaseState.TRIAGING);
        cases.open(opened);

        jdbc.update("DELETE FROM users WHERE id = ?", user);

        assertThat(cases.find(opened.id())).isEmpty();
    }

    private SupportCase inquiryCase(CaseState state) {
        return new SupportCase(
                UUID.randomUUID(),
                CaseKind.INQUIRY,
                Optional.of(inquiry),
                Optional.empty(),
                user,
                state,
                0,
                CaseTopic.BUG,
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

    private SupportCase reportCase(UUID team) {
        return new SupportCase(
                UUID.randomUUID(),
                CaseKind.REPORT,
                Optional.empty(),
                Optional.of(new SupportCase.ReportTarget("TEAM", team)),
                user,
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
}
