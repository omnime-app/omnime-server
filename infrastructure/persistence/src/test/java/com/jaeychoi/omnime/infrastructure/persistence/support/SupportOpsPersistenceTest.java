package com.jaeychoi.omnime.infrastructure.persistence.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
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

import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.decide.Operator;
import com.jaeychoi.omnime.domain.support.decide.PendingReporter;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 운영 채널의 버튼이 기대는 표들 — 운영자 짝, 보이는 닉네임, 신고한 사람들, 신고자에게 남긴 말, 콘솔에서 처리했을 때 건 닫기.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class SupportOpsPersistenceTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private NamedParameterJdbcTemplate named;

    @BeforeEach
    void setUp() {
        named = new NamedParameterJdbcTemplate(jdbc);
    }

    @Test
    void readsAnOperatorOnlyThroughALinkAndOnlyLetsActiveOperatorsAct() {
        UUID operator = admin("jimin@example.com", "OPERATOR", "ACTIVE");
        UUID viewer = admin("view@example.com", "VIEWER", "ACTIVE");
        UUID suspended = admin("gone@example.com", "OWNER", "SUSPENDED");
        link("d-1", operator);
        link("d-2", viewer);
        link("d-3", suspended);
        JdbcOperators operators = new JdbcOperators(named);

        assertThat(operators.findByChannelUser("d-1")).contains(new Operator(operator, "jimin", true));
        assertThat(operators.findByChannelUser("d-2")).map(Operator::canOperate).contains(false);
        assertThat(operators.findByChannelUser("d-3")).map(Operator::canOperate).contains(false);
        assertThat(operators.findByChannelUser("nobody")).isEmpty();
    }

    @Test
    void knowsTheNicknamesOfTeammatesSharersAndBlocksButNotStrangersSelfOrDeletedShares() {
        UUID me = user("나자신");
        UUID teammate = user("모임친구");
        UUID sharer = user("공유한사람");
        UUID blocker = user("나를차단");
        user("모르는사람");
        UUID team = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, ?, '#6366F2', now(), now())",
                team,
                new byte[] {1});
        jdbc.update(
                "INSERT INTO team_members (team_id, user_id, role, joined_at) VALUES (?, ?, 'OWNER', now())", team, me);
        jdbc.update(
                "INSERT INTO team_members (team_id, user_id, role, joined_at) VALUES (?, ?, 'MEMBER', now())",
                team,
                teammate);
        UUID schedule = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedules (id, user_id, title_enc, start_at, timezone, status) VALUES (?, ?, ?, now(), 'Asia/Seoul', 'CONFIRMED')",
                schedule,
                sharer,
                new byte[] {1});
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, 'VIEWER', now())",
                schedule,
                me);
        jdbc.update("INSERT INTO user_blocks (blocker_id, blocked_id, created_at) VALUES (?, ?, now())", blocker, me);

        UUID formerSharer = user("지운일정주인");
        UUID gone = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedules (id, user_id, title_enc, start_at, timezone, status, deleted_at, deleted_via) VALUES (?, ?, ?, now(), 'Asia/Seoul', 'CONFIRMED', now(), 'APP')",
                gone,
                formerSharer,
                new byte[] {1});
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, 'VIEWER', now())",
                gone,
                me);

        assertThat(new JdbcKnownNames(named).othersVisibleTo(me)).containsExactlyInAnyOrder("모임친구", "공유한사람", "나를차단");
    }

    @Test
    void findsEachWaitingReporterOnceAndStoresOneMessagePerReport() {
        UUID target = UUID.randomUUID();
        UUID subject = user("대상");
        UUID first = user("신고1");
        UUID second = user("신고2");
        UUID r1 = report(first, target, subject, NOW.minusSeconds(30));
        report(first, target, subject, NOW.minusSeconds(20));
        UUID r3 = report(second, target, subject, NOW.minusSeconds(10));
        JdbcCaseRecipients recipients = new JdbcCaseRecipients(named);
        SupportCase.ReportTarget key = new SupportCase.ReportTarget("TEAM", target);

        assertThat(recipients.pendingReporters(key))
                .containsExactly(new PendingReporter(first, r1), new PendingReporter(second, r3));
        assertThat(recipients.anyPendingReport(key)).contains(r1);

        JdbcReporterMessages messages = new JdbcReporterMessages(named);
        messages.record(r1, "처음 말", NOW);
        messages.record(r1, "두 번째 말", NOW);
        assertThat(jdbc.queryForObject("SELECT body FROM reporter_messages WHERE report_id = ?", String.class, r1))
                .isEqualTo("처음 말");
    }

    @Test
    void closesTheOpenCaseWhenTheConsoleAnswersButLeavesARunningButtonAlone() {
        UUID owner = user("문의한사람");
        UUID admin = admin("ops@example.com", "OPERATOR", "ACTIVE");
        JdbcSupportCases cases = new JdbcSupportCases(named);
        UUID waiting = inquiry(owner);
        UUID running = inquiry(owner);
        SupportCase waitingCase = inquiryCase(waiting, owner, CaseState.AWAITING);
        SupportCase runningCase = inquiryCase(running, owner, CaseState.DECIDING);
        cases.open(waitingCase);
        cases.open(runningCase);
        answer(waiting, admin);
        answer(running, admin);

        assertThat(cases.closeForAnsweredInquiry(waiting, NOW)).isTrue();
        assertThat(cases.closeForAnsweredInquiry(running, NOW)).isFalse();
        assertThat(cases.find(waitingCase.id()).orElseThrow())
                .satisfies(row -> assertThat(row.state()).isEqualTo(CaseState.CONFIRMED))
                .satisfies(row -> assertThat(row.decidedBy()).contains(admin));
        assertThat(cases.find(runningCase.id()).orElseThrow().state()).isEqualTo(CaseState.DECIDING);
    }

    @Test
    void closesTheOpenReportCaseByTheResolutionTheConsoleChose() {
        UUID target = UUID.randomUUID();
        UUID reporter = user("신고한사람");
        UUID admin = admin("mod@example.com", "OPERATOR", "ACTIVE");
        UUID reportId = report(reporter, target, user("대상2"), NOW);
        JdbcSupportCases cases = new JdbcSupportCases(named);
        SupportCase opened = new SupportCase(
                UUID.randomUUID(),
                CaseKind.REPORT,
                Optional.empty(),
                Optional.of(new SupportCase.ReportTarget("TEAM", target)),
                reporter,
                CaseState.AWAITING,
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
        cases.open(opened);
        jdbc.update(
                "UPDATE reports SET status = 'DISMISSED', resolution = 'NONE', resolved_by = ?, resolved_at = now() WHERE id = ?",
                admin,
                reportId);

        assertThat(cases.closeForResolvedReport(reportId, NOW)).isTrue();
        assertThat(cases.find(opened.id()).orElseThrow().state()).isEqualTo(CaseState.DISMISSED);
    }

    @Test
    void claimsEachWaitingCaseOnceForPostingAndRemembersWhereItWent() {
        UUID owner = user("올릴문의");
        JdbcSupportCases cases = new JdbcSupportCases(named);
        SupportCase waiting = inquiryCase(inquiry(owner), owner, CaseState.AWAITING);
        SupportCase triaging = inquiryCase(inquiry(owner), owner, CaseState.TRIAGING);
        cases.open(waiting);
        cases.open(triaging);

        assertThat(cases.claimUnposted(10, NOW))
                .extracting(SupportCase::id)
                .contains(waiting.id())
                .doesNotContain(triaging.id());
        assertThat(cases.claimUnposted(10, NOW)).extracting(SupportCase::id).doesNotContain(waiting.id());

        cases.recordOpsMessage(waiting.id(), "123:456");
        assertThat(cases.opsMessage(waiting.id())).contains("123:456");
        assertThat(cases.opsMessage(triaging.id())).isEmpty();
    }

    @Test
    void showsTheInquiryAndOnlyCountsOfAReport() {
        UUID owner = user("내용볼사람");
        UUID inquiryId = inquiry(owner);
        UUID target = UUID.randomUUID();
        UUID subject = user("신고대상3");
        report(user("신고자A"), target, subject, NOW.minusSeconds(60));
        report(user("신고자B"), target, subject, NOW);
        JdbcCaseDetails details = new JdbcCaseDetails(named);

        assertThat(details.inquiry(inquiryId).orElseThrow().title()).isEqualTo("제목");
        assertThat(details.report(new SupportCase.ReportTarget("TEAM", target)).orElseThrow())
                .satisfies(report -> assertThat(report.reasons()).containsEntry("SPAM", 2L))
                .satisfies(report -> assertThat(report.reporters()).isEqualTo(2));
        assertThat(details.report(new SupportCase.ReportTarget("TEAM", UUID.randomUUID())))
                .isEmpty();
    }

    @Test
    void claimsTriageOncePerWindowAndCompletesOnlyWhileTriaging() {
        UUID owner = user("분류받을사람");
        JdbcSupportCases cases = new JdbcSupportCases(named);
        SupportCase opened = inquiryCase(inquiry(owner), owner, CaseState.TRIAGING);
        cases.open(opened);

        assertThat(cases.claimForTriage(5, NOW, NOW.minusSeconds(180)))
                .extracting(SupportCase::id)
                .contains(opened.id());
        assertThat(cases.claimForTriage(5, NOW, NOW.minusSeconds(180)))
                .extracting(SupportCase::id)
                .doesNotContain(opened.id());
        assertThat(cases.claimForTriage(5, NOW.plusSeconds(600), NOW.plusSeconds(420)))
                .extracting(SupportCase::id)
                .contains(opened.id());
        assertThat(cases.triageAttempts(opened.id())).isEqualTo(2);

        assertThat(cases.completeTriage(
                        opened.id(),
                        CaseState.AUTO_REPLIED,
                        CaseTopic.HOW_TO,
                        Optional.of("까닭"),
                        Optional.of(new com.jaeychoi.omnime.domain.support.CaseProposal.SendReply()),
                        Optional.of("보낸 답"),
                        Optional.of("무시 말"),
                        NOW))
                .isTrue();
        assertThat(cases.completeTriage(
                        opened.id(),
                        CaseState.AWAITING,
                        CaseTopic.BUG,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        NOW))
                .isFalse();
        SupportCase after = cases.find(opened.id()).orElseThrow();
        assertThat(after.state()).isEqualTo(CaseState.AUTO_REPLIED);
        assertThat(after.replyOnConfirm()).contains("보낸 답");
        assertThat(cases.autoRepliesSince(owner, NOW.minusSeconds(60))).isEqualTo(1);
    }

    @Test
    void anAutomaticAnswerHasNoAdminButEveryOtherAnswerDoes() {
        UUID owner = user("자동답받을사람");
        UUID auto = inquiry(owner);
        UUID consoleless = inquiry(owner);

        jdbc.update(
                "UPDATE inquiries SET answer = '답', answered_at = now(), status = 'ANSWERED', answered_via = 'AUTO' WHERE id = ?",
                auto);
        assertThat(jdbc.queryForObject("SELECT answered_by FROM inquiries WHERE id = ?", UUID.class, auto))
                .isNull();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                        "UPDATE inquiries SET answer = '답', answered_at = now(), status = 'ANSWERED', answered_via = 'OPS' WHERE id = ?",
                        consoleless))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    void investigatesOnceRecordsTheResultAndReturnsTheCaseWithANewVersion() {
        UUID owner = user("조사받을사람");
        JdbcSupportCases cases = new JdbcSupportCases(named);
        SupportCase opened = inquiryCase(inquiry(owner), owner, CaseState.INVESTIGATING);
        cases.open(opened);

        assertThat(cases.claimForInvestigation(5, NOW, NOW.minusSeconds(300)))
                .extracting(SupportCase::id)
                .contains(opened.id());
        assertThat(cases.claimForInvestigation(5, NOW, NOW.minusSeconds(300)))
                .extracting(SupportCase::id)
                .doesNotContain(opened.id());

        cases.recordInvestigation(
                opened.id(),
                new com.jaeychoi.omnime.domain.support.investigate.Investigation(
                        com.jaeychoi.omnime.domain.support.investigate.Investigation.Outcome.CONFIRMED,
                        List.of(new com.jaeychoi.omnime.domain.support.investigate.Investigation.Finding(
                                List.of("e1"), "연결이 끊겼다")),
                        List.of(),
                        List.of(new com.jaeychoi.omnime.domain.support.investigate.Evidence(
                                "e1", "connections", Optional.empty(), "x")),
                        0,
                        com.jaeychoi.omnime.domain.support.investigate.UserGuidance.RECONNECT_CALENDAR),
                NOW);
        assertThat(cases.finishInvestigation(opened.id(), Optional.of("안내 말"), NOW))
                .isTrue();
        assertThat(cases.finishInvestigation(opened.id(), Optional.of("다시"), NOW))
                .isFalse();

        SupportCase after = cases.find(opened.id()).orElseThrow();
        assertThat(after.state()).isEqualTo(CaseState.AWAITING);
        assertThat(after.version()).isEqualTo(1);
        assertThat(after.replyOnConfirm()).contains("안내 말");
        assertThat(after.proposal()).isPresent();
        assertThat(jdbc.queryForObject(
                        "SELECT guidance FROM support_investigations WHERE case_id = ?", String.class, opened.id()))
                .isEqualTo("RECONNECT_CALENDAR");
    }

    private UUID user(String nickname) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, nickname);
        return id;
    }

    private UUID admin(String email, String role, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', ?, ?)",
                id,
                email,
                role,
                status);
        return id;
    }

    private void link(String ref, UUID admin) {
        jdbc.update(
                "INSERT INTO ops_operators (channel_user_ref, admin_id, created_at) VALUES (?, ?, now())", ref, admin);
    }

    private UUID report(UUID reporter, UUID target, UUID subject, Instant at) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO reports (id, reporter_id, target_type, target_id, subject_user_id, reason, status, created_at)
                VALUES (?, ?, 'TEAM', ?, ?, 'SPAM', 'PENDING', ?)
                """,
                id,
                reporter,
                target,
                subject,
                java.sql.Timestamp.from(at));
        return id;
    }

    private UUID inquiry(UUID owner) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO inquiries (id, user_id, category, title, content) VALUES (?, ?, 'BUG', '제목', '내용')",
                id,
                owner);
        return id;
    }

    private void answer(UUID inquiry, UUID admin) {
        jdbc.update(
                "UPDATE inquiries SET answer = '답', answered_by = ?, answered_at = now(), status = 'ANSWERED', answered_via = 'CONSOLE' WHERE id = ?",
                admin,
                inquiry);
    }

    private static SupportCase inquiryCase(UUID inquiry, UUID owner, CaseState state) {
        return new SupportCase(
                UUID.randomUUID(),
                CaseKind.INQUIRY,
                Optional.of(inquiry),
                Optional.empty(),
                owner,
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
}
