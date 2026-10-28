package com.jaeychoi.omnime.infrastructure.persistence.inquiry;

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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.inquiry.InquiryDetail;
import com.jaeychoi.omnime.domain.inquiry.InquiryInbox;
import com.jaeychoi.omnime.domain.inquiry.InquiryNote;
import com.jaeychoi.omnime.domain.inquiry.InquiryStatus;
import com.jaeychoi.omnime.domain.inquiry.InquirySummary;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 문의함 읽기를 <b>실제 Postgres에</b> 걸어 본다. 손으로 쓴 SQL이라 컬럼 이름 하나가 틀려도 컴파일은 통과한다.
 *
 * <p>못 박는 것은 넷이다 — 남의 문의와 그 안내가 보이지 않는 것, 같은 시각에 접수된 줄도 페이지를 넘기며 빠지거나 겹치지 않는 것, 읽지
 * 않음은 마지막으로 말한 때(답·중간 안내)가 마지막으로 연 때보다 뒤인 것, 그리고 연 때는 엇갈려도 늦은 쪽이 남는 것.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class JdbcInquiryInboxTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private InquiryInbox inbox;
    private UUID me;
    private UUID someoneElse;
    private UUID adminId;

    @BeforeEach
    void setUp() {
        inbox = new JdbcInquiryInbox(jdbc);
        jdbc.update("DELETE FROM support_cases");
        jdbc.update("DELETE FROM inquiries");
        me = insertUser();
        someoneElse = insertUser();
        adminId = insertAdmin();
    }

    @Test
    void listsOnlyMyInquiriesNewestFirst() {
        UUID older = insertInquiry(me, "예전 문의", NOW.minusSeconds(3600));
        UUID newer = insertInquiry(me, "새 문의", NOW);
        insertInquiry(someoneElse, "남의 문의", NOW.plusSeconds(60));

        CursorPage<InquirySummary> page = inbox.findPage(me, null, 20);

        assertThat(page.content()).extracting(InquirySummary::id).containsExactly(newer, older);
        assertThat(page.hasNext()).isFalse();
        assertThat(page.nextCursor()).isNull();
    }

    /** 같은 순간에 들어온 줄이 페이지 경계에 걸려도 빠지거나 두 번 나오지 않는다 — 커서가 {@code (created_at, id)}라서다. */
    @Test
    void pagesThroughEveryInquiryExactlyOnceEvenWhenTimesTie() {
        List<UUID> inserted = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            inserted.add(insertInquiry(me, "같은 시각 " + i, NOW));
        }
        inserted.add(insertInquiry(me, "더 예전", NOW.minusSeconds(60)));

        List<UUID> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            CursorPage<InquirySummary> page = inbox.findPage(me, cursor, 2);
            page.content().forEach(row -> seen.add(row.id()));
            cursor = page.nextCursor();
            pages++;
        } while (cursor != null);

        assertThat(seen).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(inserted);
        assertThat(seen.getLast()).isEqualTo(inserted.getLast());
        assertThat(pages).isEqualTo(3);
    }

    @Test
    void anUnreadableCursorStartsFromTheFirstPage() {
        UUID only = insertInquiry(me, "하나", NOW);

        assertThat(inbox.findPage(me, "not-a-cursor", 20).content())
                .extracting(InquirySummary::id)
                .containsExactly(only);
    }

    @Test
    void marksAnAnswerUnreadUntilItIsSeen() {
        UUID answered = insertInquiry(me, "답 온 문의", NOW);
        UUID waiting = insertInquiry(me, "기다리는 문의", NOW.minusSeconds(60));
        answer(answered);

        assertThat(inbox.findPage(me, null, 20).content())
                .extracting(InquirySummary::id, InquirySummary::status, InquirySummary::unreadAnswer)
                .containsExactly(
                        tuple(answered, InquiryStatus.ANSWERED, true), tuple(waiting, InquiryStatus.RECEIVED, false));
        assertThat(inbox.countUnread(me)).isEqualTo(1);

        inbox.markSeen(me, answered, NOW.plusSeconds(10));

        assertThat(inbox.countUnread(me)).isZero();
        assertThat(inbox.findPage(me, null, 20).content().getFirst().unreadAnswer())
                .isFalse();
    }

    /** 중간 안내도 읽지 않은 것이다. 열면 읽은 것이고, 그 뒤에 온 안내나 답은 다시 읽지 않은 것이다. */
    @Test
    void aProgressNoteIsUnreadUntilOpenedAndALaterOneIsUnreadAgain() {
        UUID waiting = insertInquiry(me, "기다리는 문의", NOW);
        UUID supportCase = openCase(waiting);
        note(supportCase, "확인하고 있어요", NOW.plusSeconds(10));

        assertThat(inbox.countUnread(me)).isEqualTo(1);
        assertThat(inbox.findPage(me, null, 20).content().getFirst().unreadAnswer())
                .isTrue();

        inbox.markSeen(me, waiting, NOW.plusSeconds(20));
        assertThat(inbox.countUnread(me)).isZero();

        note(supportCase, "조금만 더 기다려 주세요", NOW.plusSeconds(30));
        assertThat(inbox.countUnread(me)).isEqualTo(1);

        inbox.markSeen(me, waiting, NOW.plusSeconds(40));
        answerAt(waiting, NOW.plusSeconds(50));
        assertThat(inbox.countUnread(me)).isEqualTo(1);
    }

    /** 답이 오기 전에 연 때도 적는다. 그 뒤에 답이 오면 읽지 않은 것이다. */
    @Test
    void anOpenBeforeTheAnswerIsRecordedAndTheLaterAnswerIsStillUnread() {
        UUID waiting = insertInquiry(me, "기다리는 문의", NOW);

        inbox.markSeen(me, waiting, NOW.plusSeconds(1));

        assertThat(seenAt(waiting)).isEqualTo(NOW.plusSeconds(1));
        assertThat(inbox.countUnread(me)).isZero();
        answer(waiting);
        assertThat(inbox.countUnread(me)).isEqualTo(1);
    }

    /** 두 기기에서 엇갈려 들어와도 더 늦은 때가 남는다. */
    @Test
    void keepsTheLatestOpenWhenOpensCrossOver() {
        UUID answered = insertInquiry(me, "답 온 문의", NOW);
        answer(answered);

        inbox.markSeen(me, answered, NOW.plusSeconds(99));
        inbox.markSeen(me, answered, NOW.plusSeconds(10));

        assertThat(seenAt(answered)).isEqualTo(NOW.plusSeconds(99));
    }

    @Test
    void neitherReadsNorMarksSomeoneElsesInquiry() {
        UUID theirs = insertInquiry(someoneElse, "남의 문의", NOW);
        answer(theirs);

        assertThat(inbox.findOwn(me, theirs)).isEmpty();
        inbox.markSeen(me, theirs, NOW.plusSeconds(60));
        assertThat(inbox.countUnread(someoneElse)).isEqualTo(1);
        assertThat(inbox.countUnread(me)).isZero();
        assertThat(seenAt(theirs)).isNull();
    }

    /** 중간 안내는 오래된 것부터, 남의 문의 건의 안내는 섞이지 않는다. 자동 답이면 바로 답한 것이다. */
    @Test
    void theDetailCarriesItsOwnNotesOldestFirstAndWhetherItWasAnsweredDirectly() {
        UUID mine = insertInquiry(me, "내 문의", NOW);
        UUID theirs = insertInquiry(someoneElse, "남의 문의", NOW);
        UUID myCase = openCase(mine);
        note(myCase, "두 번째", NOW.plusSeconds(20));
        note(myCase, "첫 번째", NOW.plusSeconds(10));
        note(openCase(theirs), "남의 안내", NOW.plusSeconds(15));
        jdbc.update(
                "UPDATE inquiries SET answer = '이렇게 하시면 돼요', answered_at = ?, status = 'ANSWERED', answered_via = 'AUTO'"
                        + " WHERE id = ?",
                Timestamp.from(NOW.plusSeconds(30)),
                mine);

        InquiryDetail detail = inbox.findOwn(me, mine).orElseThrow();

        assertThat(detail.notes())
                .extracting(InquiryNote::body, InquiryNote::createdAt)
                .containsExactly(tuple("첫 번째", NOW.plusSeconds(10)), tuple("두 번째", NOW.plusSeconds(20)));
        assertThat(detail.answeredDirectly()).isTrue();
    }

    @Test
    void theDetailCarriesTheAnswer() {
        UUID answered = insertInquiry(me, "답 온 문의", NOW);
        answer(answered);

        InquiryDetail detail = inbox.findOwn(me, answered).orElseThrow();

        assertThat(detail)
                .extracting(InquiryDetail::title, InquiryDetail::content, InquiryDetail::answer, InquiryDetail::status)
                .containsExactly("답 온 문의", "본문", "업데이트해 주세요", InquiryStatus.ANSWERED);
        assertThat(detail.answeredAt()).isEqualTo(NOW.plusSeconds(5));
        assertThat(detail.createdAt()).isEqualTo(NOW);
        assertThat(detail.notes()).isEmpty();
        assertThat(detail.answeredDirectly()).isFalse();
    }

    private void answer(UUID inquiryId) {
        answerAt(inquiryId, NOW.plusSeconds(5));
    }

    private void answerAt(UUID inquiryId, Instant at) {
        jdbc.update(
                "UPDATE inquiries SET answer = '업데이트해 주세요', answered_by = ?, answered_at = ?, status = 'ANSWERED', answered_via = 'CONSOLE'"
                        + " WHERE id = ?",
                adminId,
                Timestamp.from(at),
                inquiryId);
    }

    private UUID openCase(UUID inquiryId) {
        UUID id = UUID.randomUUID();
        UUID owner = jdbc.queryForObject("SELECT user_id FROM inquiries WHERE id = ?", UUID.class, inquiryId);
        jdbc.update(
                """
                INSERT INTO support_cases (id, kind, inquiry_id, owner_id, state, topic, created_at, updated_at)
                VALUES (?, 'INQUIRY', ?, ?, 'AWAITING', 'BUG', now(), now())
                """,
                id,
                inquiryId,
                owner);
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

    private Instant seenAt(UUID inquiryId) {
        Timestamp at = jdbc.queryForObject("SELECT seen_at FROM inquiries WHERE id = ?", Timestamp.class, inquiryId);
        return at == null ? null : at.toInstant();
    }

    private UUID insertInquiry(UUID userId, String title, Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO inquiries (id, user_id, category, title, content, contact_email, status, created_at)
                VALUES (?, ?, 'BUG', ?, '본문', 'me@example.com', 'RECEIVED', ?)
                """,
                id,
                userId,
                title,
                Timestamp.from(createdAt));
        return id;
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
