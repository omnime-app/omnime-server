package com.jaeychoi.omnime.infrastructure.persistence.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.moderation.report.ReportReason;
import com.jaeychoi.omnime.domain.moderation.report.ReportTargetType;
import com.jaeychoi.omnime.domain.moderation.report.inbox.MyReportDetail;
import com.jaeychoi.omnime.domain.moderation.report.inbox.MyReportStatus;
import com.jaeychoi.omnime.domain.moderation.report.inbox.MyReportSummary;
import com.jaeychoi.omnime.domain.moderation.report.inbox.ReportInbox;
import com.jaeychoi.omnime.domain.moderation.report.inbox.ReportNote;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 내 신고 읽기를 <b>실제 Postgres에</b> 걸어 본다. 손으로 쓴 SQL이라 칸 이름 하나가 틀려도 컴파일은 통과한다.
 *
 * <p>못 박는 것 — 남의 신고는 없는 것과 같다, 조치함과 문제 없음은 같은 "처리함"으로만 읽힌다, 중간 안내는 같은 대상의 건에서 이 신고를
 * 접수한 뒤부터 처리할 때까지 온 것만이다, 읽지 않음은 마지막으로 말한 때가 마지막으로 연 때보다 뒤인 것이다.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class JdbcReportInboxTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private ReportInbox inbox;
    private UUID me;
    private UUID someoneElse;
    private UUID subject;
    private UUID adminId;

    @BeforeEach
    void setUp() {
        inbox = new JdbcReportInbox(new NamedParameterJdbcTemplate(jdbc));
        jdbc.update("DELETE FROM support_cases");
        jdbc.update("DELETE FROM reports");
        me = insertUser();
        someoneElse = insertUser();
        subject = insertUser();
        adminId = insertAdmin();
    }

    @Test
    void listsOnlyMyReportsNewestFirst() {
        UUID older = report(me, UUID.randomUUID(), NOW.minusSeconds(3600));
        UUID newer = report(me, UUID.randomUUID(), NOW);
        report(someoneElse, UUID.randomUUID(), NOW.plusSeconds(60));

        CursorPage<MyReportSummary> page = inbox.findPage(me, null, 20);

        assertThat(page.content()).extracting(MyReportSummary::id).containsExactly(newer, older);
        assertThat(page.content().getFirst())
                .extracting(MyReportSummary::targetType, MyReportSummary::reason, MyReportSummary::status)
                .containsExactly(ReportTargetType.TEAM, ReportReason.SPAM, MyReportStatus.RECEIVED);
        assertThat(page.hasNext()).isFalse();
        assertThat(page.nextCursor()).isNull();
    }

    /** 같은 순간에 들어온 줄이 페이지 경계에 걸려도 빠지거나 두 번 나오지 않는다. 읽을 수 없는 커서는 첫 페이지다. */
    @Test
    void pagesThroughEveryReportExactlyOnceEvenWhenTimesTie() {
        List<UUID> inserted = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            inserted.add(report(me, UUID.randomUUID(), NOW));
        }
        inserted.add(report(me, UUID.randomUUID(), NOW.minusSeconds(60)));

        List<UUID> seen = new ArrayList<>();
        String cursor = null;
        do {
            CursorPage<MyReportSummary> page = inbox.findPage(me, cursor, 2);
            page.content().forEach(row -> seen.add(row.id()));
            cursor = page.nextCursor();
        } while (cursor != null);

        assertThat(seen).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(inserted);
        assertThat(seen.getLast()).isEqualTo(inserted.getLast());
        assertThat(inbox.findPage(me, "not-a-cursor", 20).content()).hasSize(6);
    }

    /** 남의 신고는 읽을 수도, 읽음을 적을 수도 없다. 주인에게는 그대로 읽지 않은 것이다. */
    @Test
    void neitherReadsNorMarksSomeoneElsesReport() {
        UUID theirs = report(someoneElse, UUID.randomUUID(), NOW);
        resolve(theirs, "ACTIONED", "SUSPEND_USER", NOW.plusSeconds(10));

        assertThat(inbox.findOwn(me, theirs)).isEmpty();
        inbox.markSeen(me, theirs, NOW.plusSeconds(60));

        assertThat(inbox.countUnread(someoneElse)).isEqualTo(1);
        assertThat(inbox.countUnread(me)).isZero();
        assertThat(seenAt(theirs)).isNull();
    }

    /** 조치함과 문제 없음은 신고한 사람에게 같은 "처리함"이다. 다른 것은 때와 남긴 말뿐이다. */
    @Test
    void actionedAndDismissedReadTheSameExceptForTimeAndMessage() {
        UUID actioned = report(me, UUID.randomUUID(), NOW);
        UUID dismissed = report(me, UUID.randomUUID(), NOW.minusSeconds(1));
        resolve(actioned, "ACTIONED", "SUSPEND_USER", NOW.plusSeconds(10));
        resolve(dismissed, "DISMISSED", "NONE", NOW.plusSeconds(20));
        message(actioned, "조치했어요");
        message(dismissed, "문제를 찾지 못했어요");

        MyReportDetail one = inbox.findOwn(me, actioned).orElseThrow();
        MyReportDetail other = inbox.findOwn(me, dismissed).orElseThrow();

        assertThat(one.status()).isEqualTo(MyReportStatus.ANSWERED);
        assertThat(other.status()).isEqualTo(MyReportStatus.ANSWERED);
        assertThat(one.answeredAt()).isEqualTo(NOW.plusSeconds(10));
        assertThat(one.answer()).isEqualTo("조치했어요");
        assertThat(other.answer()).isEqualTo("문제를 찾지 못했어요");
        assertThat(inbox.findPage(me, null, 20).content())
                .extracting(MyReportSummary::status, MyReportSummary::unread)
                .containsOnly(tuple(MyReportStatus.ANSWERED, true));
    }

    /**
     * 안내는 같은 대상의 신고 건에서, 이 신고를 접수한 뒤부터 처리할 때까지 온 것만이다 — 안내 알림이 간 사람과 같다. 앞서 닫힌 건의 안내라도
     * 그 사이에 왔으면 들고, 다른 대상의 안내는 섞이지 않는다.
     */
    @Test
    void notesAreThoseOfTheSameTargetBetweenReportingAndResolutionOldestFirst() {
        UUID target = UUID.randomUUID();
        UUID mine = report(me, target, NOW);
        UUID closedCase = reportCase(target, "AUTO_REPLIED");
        UUID openCase = reportCase(target, "AWAITING");
        note(closedCase, "접수 전 안내", NOW.minusSeconds(10));
        note(openCase, "두 번째 안내", NOW.plusSeconds(20));
        note(closedCase, "첫 번째 안내", NOW.plusSeconds(10));
        note(reportCase(UUID.randomUUID(), "AWAITING"), "다른 대상의 안내", NOW.plusSeconds(15));
        resolve(mine, "DISMISSED", "NONE", NOW.plusSeconds(30));
        note(openCase, "처리 뒤 안내", NOW.plusSeconds(40));

        MyReportDetail detail = inbox.findOwn(me, mine).orElseThrow();

        assertThat(detail.notes())
                .extracting(ReportNote::body, ReportNote::createdAt)
                .containsExactly(tuple("첫 번째 안내", NOW.plusSeconds(10)), tuple("두 번째 안내", NOW.plusSeconds(20)));
        assertThat(detail.answer()).isNull();
    }

    /** 중간 안내가 오면 읽지 않은 것이고, 열면 읽은 것이고, 그 뒤에 처리되면 다시 읽지 않은 것이다. */
    @Test
    void aNoteOrTheResolutionAfterTheLastOpenIsUnread() {
        UUID target = UUID.randomUUID();
        UUID mine = report(me, target, NOW);
        assertThat(inbox.countUnread(me)).isZero();

        note(reportCase(target, "AWAITING"), "확인하고 있어요", NOW.plusSeconds(10));
        assertThat(inbox.countUnread(me)).isEqualTo(1);
        assertThat(inbox.findPage(me, null, 20).content().getFirst().unread()).isTrue();

        inbox.markSeen(me, mine, NOW.plusSeconds(20));
        assertThat(inbox.countUnread(me)).isZero();

        resolve(mine, "ACTIONED", "HIDE_TEAM", NOW.plusSeconds(30));
        assertThat(inbox.countUnread(me)).isEqualTo(1);

        inbox.markSeen(me, mine, NOW.plusSeconds(40));
        assertThat(inbox.countUnread(me)).isZero();
        assertThat(inbox.findPage(me, null, 20).content().getFirst().unread()).isFalse();
    }

    /** 두 기기에서 엇갈려 들어와도 더 늦은 때가 남는다. */
    @Test
    void keepsTheLatestOpenWhenOpensCrossOver() {
        UUID mine = report(me, UUID.randomUUID(), NOW);

        inbox.markSeen(me, mine, NOW.plusSeconds(99));
        inbox.markSeen(me, mine, NOW.plusSeconds(10));

        assertThat(seenAt(mine)).isEqualTo(NOW.plusSeconds(99));
    }

    private UUID report(UUID reporter, UUID target, Instant at) {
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
                Timestamp.from(at));
        return id;
    }

    private void resolve(UUID reportId, String status, String resolution, Instant at) {
        jdbc.update(
                "UPDATE reports SET status = ?, resolution = ?, resolved_by = ?, resolved_at = ? WHERE id = ?",
                status,
                resolution,
                adminId,
                Timestamp.from(at),
                reportId);
    }

    private void message(UUID reportId, String body) {
        jdbc.update("INSERT INTO reporter_messages (report_id, body, created_at) VALUES (?, ?, now())", reportId, body);
    }

    private UUID reportCase(UUID target, String state) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO support_cases (id, kind, target_type, target_id, owner_id, state, topic, created_at, updated_at)
                VALUES (?, 'REPORT', 'TEAM', ?, ?, ?, 'COMPLAINT', now(), now())
                """,
                id,
                target,
                me,
                state);
        return id;
    }

    private void note(UUID caseId, String body, Instant at) {
        jdbc.update(
                "INSERT INTO support_progress_notes (id, case_id, body, sent_by, created_at) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(),
                caseId,
                body,
                adminId,
                Timestamp.from(at));
    }

    private Instant seenAt(UUID reportId) {
        Timestamp at = jdbc.queryForObject("SELECT seen_at FROM reports WHERE id = ?", Timestamp.class, reportId);
        return at == null ? null : at.toInstant();
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')",
                id,
                "e2e-" + id.toString().substring(0, 8));
        return id;
    }

    private UUID insertAdmin() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role, status) VALUES (?, ?, 'x', 'OPERATOR', 'ACTIVE')",
                id,
                "operator-" + id + "@omnime.test");
        return id;
    }
}
