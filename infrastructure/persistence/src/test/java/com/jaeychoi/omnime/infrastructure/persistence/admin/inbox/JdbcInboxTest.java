package com.jaeychoi.omnime.infrastructure.persistence.admin.inbox;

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

import com.jaeychoi.omnime.domain.admin.inbox.InboxItem;
import com.jaeychoi.omnime.domain.admin.inbox.InboxQuery;
import com.jaeychoi.omnime.domain.admin.inbox.InboxView;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.CursorPage;

/** 처리함 — 열린 칸은 오래 기다린 차례·닫힌 칸은 최근 차례로 커서가 이어지고, 게시·답한 길·자동 답 검토 필요가 표의 값으로 갈린다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcInboxTest {

    private static final Instant NOW = Instant.parse("2026-11-02T03:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcInbox inbox;
    private UUID adminId;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM support_cases");
        jdbc.update("DELETE FROM reports");
        jdbc.update("DELETE FROM inquiries");
        inbox = new JdbcInbox(new NamedParameterJdbcTemplate(jdbc));
        adminId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role) VALUES (?, ?, 'x', 'OWNER')",
                adminId,
                "inbox-" + adminId + "@omnime.test");
    }

    @Test
    void openCasesPageOldestFirstByCursor() {
        UUID owner = user();
        UUID first = inquiryCase(owner, "AWAITING", NOW.minusSeconds(3 * 3_600));
        UUID second = reportCase(owner, "TRIAGING", NOW.minusSeconds(2 * 3_600));
        UUID third = inquiryCase(owner, "INVESTIGATING", NOW.minusSeconds(3_600));
        inquiryCase(owner, "CONFIRMED", NOW.minusSeconds(4 * 3_600));

        CursorPage<InboxItem> page = inbox.findPage(query(InboxView.OPEN, null, null, 2));
        CursorPage<InboxItem> next = inbox.findPage(query(InboxView.OPEN, null, page.nextCursor(), 2));

        assertThat(page.content()).extracting(InboxItem::caseId).containsExactly(first, second);
        assertThat(page.hasNext()).isTrue();
        assertThat(next.content()).extracting(InboxItem::caseId).containsExactly(third);
        assertThat(next.hasNext()).isFalse();
        assertThat(next.nextCursor()).isNull();
        assertThat(inbox.findPage(query(InboxView.OPEN, "REPORT", null, 10)).content())
                .extracting(InboxItem::caseId)
                .containsExactly(second);
    }

    @Test
    void closedCasesPageNewestFirstAndCarryHowTheyWereAnswered() {
        UUID owner = user();
        UUID older = inquiryCase(owner, "CONFIRMED", NOW.minusSeconds(5 * 3_600));
        answer(older, "CONSOLE", NOW.minusSeconds(4 * 3_600));
        UUID newer = inquiryCase(owner, "CONFIRMED", NOW.minusSeconds(2 * 3_600));
        answer(newer, "OPS", NOW.minusSeconds(3_600));
        inquiryCase(owner, "AWAITING", NOW.minusSeconds(3_600));

        CursorPage<InboxItem> page = inbox.findPage(query(InboxView.CLOSED, null, null, 1));
        CursorPage<InboxItem> next = inbox.findPage(query(InboxView.CLOSED, null, page.nextCursor(), 1));

        assertThat(page.content()).singleElement().satisfies(item -> {
            assertThat(item.caseId()).isEqualTo(newer);
            assertThat(item.answeredVia()).isEqualTo("OPS");
            assertThat(item.decision()).isEqualTo("REPLY");
            assertThat(item.closedAt()).isEqualTo(NOW.minusSeconds(3_600));
            assertThat(item.inquiryCategory()).isEqualTo("BUG");
        });
        assertThat(next.content()).extracting(InboxItem::caseId).containsExactly(older);
        assertThat(next.content().getFirst().answeredVia()).isEqualTo("CONSOLE");
    }

    @Test
    void anAutoReplyFollowedByAnotherInquiryNeedsReview() {
        UUID asksAgain = user();
        UUID reviewed = inquiryCase(asksAgain, "AUTO_REPLIED", NOW.minusSeconds(50 * 3_600));
        answer(reviewed, "AUTO", NOW.minusSeconds(50 * 3_600 - 60));
        inquiryCase(asksAgain, "AWAITING", NOW.minusSeconds(49 * 3_600));
        UUID quiet = user();
        UUID fine = inquiryCase(quiet, "AUTO_REPLIED", NOW.minusSeconds(40 * 3_600));
        answer(fine, "AUTO", NOW.minusSeconds(40 * 3_600 - 60));
        inquiryCase(quiet, "AWAITING", NOW.minusSeconds(3_600));

        List<InboxItem> items =
                inbox.findPage(query(InboxView.CLOSED, null, null, 10)).content();

        assertThat(items).extracting(InboxItem::caseId).containsExactly(fine, reviewed);
        assertThat(items).extracting(InboxItem::autoReplyNeedsReview).containsExactly(false, true);
        assertThat(items).extracting(InboxItem::answeredVia).containsExactly("AUTO", "AUTO");
        assertThat(items.getFirst().decision()).isNull();
    }

    @Test
    void opsPostAndPendingReportsAreReadFromTheTables() {
        UUID owner = user();
        UUID posted = reportCase(owner, "AWAITING", NOW.minusSeconds(400));
        UUID failed = reportCase(owner, "AWAITING", NOW.minusSeconds(300));
        UUID posting = reportCase(owner, "AWAITING", NOW.minusSeconds(200));
        UUID notYet = reportCase(owner, "TRIAGING", NOW.minusSeconds(100));
        jdbc.update(
                "UPDATE support_cases SET ops_post_attempted_at = ?, ops_message_ref = 'm-1' WHERE id = ?",
                ts(NOW.minusSeconds(390)),
                posted);
        jdbc.update(
                "UPDATE support_cases SET ops_post_attempted_at = ? WHERE id = ?", ts(NOW.minusSeconds(290)), failed);
        jdbc.update(
                "UPDATE support_cases SET ops_post_attempted_at = ? WHERE id = ?", ts(NOW.minusSeconds(5)), posting);
        UUID target = jdbc.queryForObject("SELECT target_id FROM support_cases WHERE id = ?", UUID.class, posted);
        report(user(), target, "DISMISSED", NOW.minusSeconds(900));
        UUID oldestPending = report(owner, target, "PENDING", NOW.minusSeconds(600));
        report(user(), target, "PENDING", NOW.minusSeconds(60));

        List<InboxItem> items =
                inbox.findPage(query(InboxView.OPEN, null, null, 10)).content();

        assertThat(items).extracting(InboxItem::caseId).containsExactly(posted, failed, posting, notYet);
        assertThat(items)
                .extracting(InboxItem::opsPost)
                .containsExactly(
                        InboxItem.OpsPost.POSTED,
                        InboxItem.OpsPost.FAILED,
                        InboxItem.OpsPost.POSTING,
                        InboxItem.OpsPost.NOT_ATTEMPTED);
        assertThat(items).extracting(InboxItem::pendingReports).containsExactly(2, 0, 0, 0);
        // 신고 상세로 바로 가는 열쇠 — 처리 대기 신고 중 가장 오래된 것. 처리한 신고는 고르지 않는다.
        assertThat(items).extracting(InboxItem::reportId).containsExactly(oldestPending, null, null, null);
        assertThat(items.getFirst().targetType()).isEqualTo("USER");
        assertThat(items.getFirst().answeredVia()).isNull();
        assertThat(items.getFirst().ownerId()).isEqualTo(owner);
    }

    @Test
    void oneStateIsReadAlone() {
        UUID owner = user();
        inquiryCase(owner, "AWAITING", NOW.minusSeconds(300));
        UUID triaging = inquiryCase(owner, "TRIAGING", NOW.minusSeconds(200));

        CursorPage<InboxItem> page = inbox.findPage(new InboxQuery(
                List.of("TRIAGING"), true, null, null, 10, NOW, Duration.ofMinutes(1), Duration.ofHours(24)));

        assertThat(page.content()).extracting(InboxItem::caseId).containsExactly(triaging);
    }

    private InboxQuery query(InboxView view, String kind, String cursor, int limit) {
        return new InboxQuery(
                view.states(),
                view.oldestFirst(),
                kind,
                cursor,
                limit,
                NOW,
                Duration.ofMinutes(1),
                Duration.ofHours(24));
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)",
                id,
                "u-" + id.toString().substring(0, 12));
        return id;
    }

    private UUID inquiryCase(UUID owner, String state, Instant createdAt) {
        UUID inquiryId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO inquiries (id, user_id, category, title, content, created_at)
                VALUES (?, ?, 'BUG', '제목', '내용', ?)
                """,
                inquiryId,
                owner,
                ts(createdAt));
        UUID id = UUID.randomUUID();
        boolean decided = state.equals("CONFIRMED") || state.equals("DISMISSED");
        jdbc.update(
                """
                INSERT INTO support_cases (id, kind, inquiry_id, owner_id, state, topic, created_at, updated_at,
                                           decided_by, decision, decided_at)
                VALUES (?, 'INQUIRY', ?, ?, ?, 'BUG', ?, ?, ?, ?, ?)
                """,
                id,
                inquiryId,
                owner,
                state,
                ts(createdAt),
                ts(createdAt),
                decided ? adminId : null,
                decided ? "REPLY" : null,
                decided ? ts(createdAt.plusSeconds(3_600)) : null);
        return id;
    }

    /** 이 건의 문의에 답을 적는다. 자동 답이면 답한 관리자가 없다. */
    private void answer(UUID caseId, String via, Instant answeredAt) {
        jdbc.update(
                """
                UPDATE inquiries SET status = 'ANSWERED', answer = '답', answered_at = ?, answered_via = ?, answered_by = ?
                 WHERE id = (SELECT inquiry_id FROM support_cases WHERE id = ?)
                """,
                ts(answeredAt),
                via,
                via.equals("AUTO") ? null : adminId,
                caseId);
        jdbc.update("UPDATE support_cases SET updated_at = ? WHERE id = ?", ts(answeredAt), caseId);
    }

    private UUID reportCase(UUID owner, String state, Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO support_cases (id, kind, target_type, target_id, owner_id, state, topic, created_at, updated_at)
                VALUES (?, 'REPORT', 'USER', ?, ?, ?, 'REPORT', ?, ?)
                """,
                id,
                UUID.randomUUID(),
                owner,
                state,
                ts(createdAt),
                ts(createdAt));
        return id;
    }

    private UUID report(UUID reporter, UUID target, String status) {
        return report(reporter, target, status, NOW);
    }

    private UUID report(UUID reporter, UUID target, String status, Instant createdAt) {
        boolean resolved = !status.equals("PENDING");
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO reports (id, reporter_id, target_type, target_id, subject_user_id, reason, status, resolution,
                                     resolved_by, resolved_at, created_at)
                VALUES (?, ?, 'USER', ?, ?, 'SPAM', ?, ?, ?, ?, ?)
                """,
                id,
                reporter,
                target,
                target,
                status,
                resolved ? "NONE" : null,
                resolved ? adminId : null,
                resolved ? ts(NOW) : null,
                ts(createdAt));
        return id;
    }

    private static Timestamp ts(Instant at) {
        return at == null ? null : Timestamp.from(at);
    }
}
