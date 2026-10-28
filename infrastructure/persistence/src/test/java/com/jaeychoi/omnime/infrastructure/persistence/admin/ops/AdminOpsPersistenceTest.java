package com.jaeychoi.omnime.infrastructure.persistence.admin.ops;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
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

import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.ops.AdminSupportCase;
import com.jaeychoi.omnime.domain.admin.ops.OpsOperatorLink;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** 콘솔의 운영 채널 짝(맺기·바꾸기·뺏기 막기·풀기)과 문의·신고에 딸린 운영 건 고르기. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class AdminOpsPersistenceTest {

    private static final Instant NOW = Instant.parse("2026-10-29T09:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcOpsOperatorLinks links;
    private JdbcAdminSupportCases cases;

    @BeforeEach
    void setUp() {
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        links = new JdbcOpsOperatorLinks(named);
        cases = new JdbcAdminSupportCases(named);
    }

    @Test
    void listsOnlyActiveOperatorsAndOwnersWithTheirLinkOrNull() {
        UUID operator = admin("op-" + UUID.randomUUID() + "@omnime.test", "OPERATOR", "ACTIVE");
        UUID owner = admin("own-" + UUID.randomUUID() + "@omnime.test", "OWNER", "ACTIVE");
        UUID viewer = admin("view-" + UUID.randomUUID() + "@omnime.test", "VIEWER", "ACTIVE");
        UUID suspended = admin("gone-" + UUID.randomUUID() + "@omnime.test", "OWNER", "SUSPENDED");
        String ref = ref();
        links.link(owner, ref, NOW);

        assertThat(links.list())
                .extracting(OpsOperatorLink::adminId)
                .contains(operator, owner)
                .doesNotContain(viewer, suspended);
        assertThat(links.find(owner)).get().satisfies(row -> {
            assertThat(row.role()).isEqualTo(AdminRole.OWNER);
            assertThat(row.channelUserRef()).isEqualTo(ref);
            assertThat(row.linkedAt()).isEqualTo(NOW);
        });
        assertThat(links.find(operator)).get().satisfies(row -> {
            assertThat(row.channelUserRef()).isNull();
            assertThat(row.linkedAt()).isNull();
        });
        assertThat(links.find(viewer)).isEmpty();
    }

    @Test
    void replacingTheOwnLinkWorksButTakingAnotherAdminsChannelUserChangesNothing() {
        UUID first = admin("a-" + UUID.randomUUID() + "@omnime.test", "OPERATOR", "ACTIVE");
        UUID second = admin("b-" + UUID.randomUUID() + "@omnime.test", "OPERATOR", "ACTIVE");
        String old = ref();
        String fresh = ref();
        String others = ref();
        links.link(first, old, NOW);
        links.link(second, others, NOW);

        assertThat(links.link(first, fresh, NOW.plusSeconds(60))).isTrue();
        assertThat(links.link(first, fresh, NOW.plusSeconds(120))).isTrue();
        assertThat(links.link(first, others, NOW.plusSeconds(180))).isFalse();
        assertThat(links.link(admin("c-" + UUID.randomUUID() + "@omnime.test", "OWNER", "ACTIVE"), others, NOW))
                .isFalse();

        assertThat(links.find(first)).get().satisfies(row -> {
            assertThat(row.channelUserRef()).isEqualTo(fresh);
            assertThat(row.linkedAt()).isEqualTo(NOW.plusSeconds(60));
        });
        assertThat(links.find(second).map(OpsOperatorLink::channelUserRef)).contains(others);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM ops_operators WHERE channel_user_ref = ?", Integer.class, old))
                .isZero();
    }

    @Test
    void unlinkingReturnsTheRemovedChannelUserOnce() {
        UUID operator = admin("u-" + UUID.randomUUID() + "@omnime.test", "OPERATOR", "ACTIVE");
        String ref = ref();
        links.link(operator, ref, NOW);

        assertThat(links.unlink(operator)).contains(ref);
        assertThat(links.unlink(operator)).isEmpty();
    }

    @Test
    void readsAnInquiryCaseWithItsNotesDecisionAndInvestigation() {
        String email = "jaey-" + UUID.randomUUID() + "@omnime.test";
        UUID operator = admin(email, "OPERATOR", "ACTIVE");
        UUID owner = user();
        UUID inquiry = inquiry(owner);
        UUID caseId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO support_cases (id, kind, inquiry_id, owner_id, state, version, topic, ops_reason, proposal_kind,
                    reply_on_confirm, reply_on_dismiss, progress_notes, decided_by, decision, decided_at, created_at, updated_at)
                VALUES (?, 'INQUIRY', ?, ?, 'CONFIRMED', 3, 'BUG', '도움말에 없는 질문', 'SEND_REPLY', '확인 글', '무시 글', 1, ?,
                    'REPLY', ?, ?, ?)
                """,
                caseId,
                inquiry,
                owner,
                operator,
                at(NOW.plusSeconds(600)),
                at(NOW),
                at(NOW.plusSeconds(600)));
        jdbc.update(
                "INSERT INTO support_progress_notes (id, case_id, body, sent_by, created_at) VALUES (?, ?, '살펴보고 있습니다', ?, ?)",
                UUID.randomUUID(),
                caseId,
                operator,
                at(NOW.plusSeconds(60)));
        jdbc.update(
                """
                INSERT INTO support_investigations (id, case_id, outcome, guidance, result, created_at)
                VALUES (?, ?, 'CONFIRMED', 'RECONNECT_CALENDAR', CAST(? AS jsonb), ?)
                """,
                UUID.randomUUID(),
                caseId,
                """
                {"findings":[{"evidenceIds":["e1"],"statement":"구글 토큰 갱신 실패"}],"gaps":["기기 쪽 기록 없음"],
                 "evidence":[{"id":"e1","source":"log","text":"refresh failed"}],"dropped":1}
                """,
                at(NOW.plusSeconds(300)));

        AdminSupportCase found = cases.forInquiry(inquiry).orElseThrow();

        assertThat(found.id()).isEqualTo(caseId);
        assertThat(found.state()).isEqualTo("CONFIRMED");
        assertThat(found.proposal()).isEqualTo(new AdminSupportCase.Proposal("SEND_REPLY", null, null));
        assertThat(found.decision())
                .isEqualTo(new AdminSupportCase.Decision("REPLY", operator, email, NOW.plusSeconds(600)));
        assertThat(found.progressNotes())
                .containsExactly(new AdminSupportCase.ProgressNote("살펴보고 있습니다", operator, email, NOW.plusSeconds(60)));
        assertThat(found.investigations()).singleElement().satisfies(investigation -> {
            assertThat(investigation.outcome()).isEqualTo("CONFIRMED");
            assertThat(investigation.guidance()).isEqualTo("RECONNECT_CALENDAR");
            assertThat(investigation.findings())
                    .containsExactly(new AdminSupportCase.Finding(List.of("e1"), "구글 토큰 갱신 실패"));
            assertThat(investigation.gaps()).containsExactly("기기 쪽 기록 없음");
            assertThat(investigation.evidence())
                    .containsExactly(new AdminSupportCase.Evidence("e1", "log", "refresh failed"));
            assertThat(investigation.droppedUnsupported()).isEqualTo(1);
        });
        assertThat(cases.forInquiry(inquiry(owner))).isEmpty();
    }

    /**
     * 같은 대상에 건이 셋 — 오래전에 닫힌 건, 이 신고를 닫은 건, 그 뒤에 새로 열린 건. 처리한 신고는 자기를 닫은 건을, 새로 들어온 처리 대기
     * 신고는 열린 건을 본다.
     */
    @Test
    void aResolvedReportSeesTheCaseThatClosedItAndAPendingOneSeesTheOpenCase() {
        UUID operator = admin("r-" + UUID.randomUUID() + "@omnime.test", "OPERATOR", "ACTIVE");
        UUID reporter = user();
        UUID target = UUID.randomUUID();
        Instant day = NOW;
        reportCase(
                reporter, target, "DISMISSED", day.minus(Duration.ofDays(10)), day.minus(Duration.ofDays(9)), operator);
        UUID closing = reportCase(
                reporter, target, "CONFIRMED", day.minus(Duration.ofDays(2)), day.minus(Duration.ofDays(1)), operator);
        UUID open = reportCase(reporter, target, "AWAITING", day.minusSeconds(60), null, null);
        UUID resolved =
                report(reporter, target, day.minus(Duration.ofDays(2)).plusSeconds(1), day.minus(Duration.ofDays(1)));
        UUID pending = report(reporter, target, day.minusSeconds(30), null);

        assertThat(cases.forReport(resolved).map(AdminSupportCase::id)).contains(closing);
        assertThat(cases.forReport(pending).map(AdminSupportCase::id)).contains(open);
        assertThat(cases.forReport(UUID.randomUUID())).isEmpty();
    }

    @Test
    void aReportWithoutAMatchingCaseHasNone() {
        UUID reporter = user();

        assertThat(cases.forReport(report(reporter, UUID.randomUUID(), NOW, null)))
                .isEmpty();
    }

    private UUID reportCase(UUID owner, UUID target, String state, Instant created, Instant decided, UUID admin) {
        UUID id = UUID.randomUUID();
        boolean closed = decided != null;
        jdbc.update(
                """
                INSERT INTO support_cases (id, kind, target_type, target_id, owner_id, state, version, topic, decided_by, decision,
                    decided_at, created_at, updated_at)
                VALUES (?, 'REPORT', 'TEAM', ?, ?, ?, 1, 'REPORT', ?, ?, ?, ?, ?)
                """,
                id,
                target,
                owner,
                state,
                admin,
                closed ? ("DISMISSED".equals(state) ? "DISMISS" : "CONFIRM") : null,
                closed ? at(decided) : null,
                at(created),
                at(closed ? decided : created));
        return id;
    }

    private UUID report(UUID reporter, UUID target, Instant created, Instant resolved) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO reports (id, reporter_id, target_type, target_id, subject_user_id, reason, status, resolution,
                    resolved_by, resolved_at, created_at)
                VALUES (?, ?, 'TEAM', ?, ?, 'SPAM', ?, ?, ?, ?, ?)
                """,
                id,
                reporter,
                target,
                reporter,
                resolved == null ? "PENDING" : "ACTIONED",
                resolved == null ? null : "HIDE_TEAM",
                resolved == null ? null : UUID.randomUUID(),
                resolved == null ? null : at(resolved),
                at(created));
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

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)",
                id,
                "ops-" + id.toString().substring(0, 8));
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

    /** 컨테이너를 나눠 쓰므로 시험마다 겹치지 않는 18자리 id를 만든다. */
    private static String ref() {
        return String.valueOf(100_000_000_000_000_000L
                + Math.floorMod(UUID.randomUUID().getMostSignificantBits(), 800_000_000_000_000_000L));
    }

    private static Timestamp at(Instant instant) {
        return Timestamp.from(instant);
    }
}
