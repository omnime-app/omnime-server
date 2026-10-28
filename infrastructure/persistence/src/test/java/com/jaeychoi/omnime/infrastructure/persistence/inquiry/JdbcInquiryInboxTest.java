package com.jaeychoi.omnime.infrastructure.persistence.inquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.inquiry.InquiryDetail;
import com.jaeychoi.omnime.domain.inquiry.InquiryInbox;
import com.jaeychoi.omnime.domain.inquiry.InquiryStatus;
import com.jaeychoi.omnime.domain.inquiry.InquirySummary;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 문의함 읽기를 <b>실제 Postgres에</b> 걸어 본다. 손으로 쓴 SQL이라 컬럼 이름 하나가 틀려도 컴파일은 통과한다.
 *
 * <p>못 박는 것은 넷이다 — 남의 문의가 보이지 않는 것, 같은 시각에 접수된 줄도 페이지를 넘기며 빠지거나 겹치지 않는 것, 읽음은 답이 있는
 * 문의에 한 번만 적히는 것, 그리고 답 없는 문의에 읽음을 적을 수 없게 표가 막는 것.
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
        assertThat(inbox.countUnreadAnswers(me)).isEqualTo(1);

        inbox.markAnswerSeen(me, answered, NOW.plusSeconds(10));

        assertThat(inbox.countUnreadAnswers(me)).isZero();
        assertThat(inbox.findPage(me, null, 20).content().getFirst().unreadAnswer())
                .isFalse();
    }

    /** 두 기기에서 열어도 처음 연 때가 남는다. */
    @Test
    void keepsTheFirstTimeTheAnswerWasSeen() {
        UUID answered = insertInquiry(me, "답 온 문의", NOW);
        answer(answered);

        inbox.markAnswerSeen(me, answered, NOW.plusSeconds(10));
        inbox.markAnswerSeen(me, answered, NOW.plusSeconds(99));

        assertThat(inbox.findOwn(me, answered).orElseThrow().answerSeenAt()).isEqualTo(NOW.plusSeconds(10));
    }

    @Test
    void neitherReadsNorMarksSomeoneElsesInquiry() {
        UUID theirs = insertInquiry(someoneElse, "남의 문의", NOW);
        answer(theirs);

        assertThat(inbox.findOwn(me, theirs)).isEmpty();
        inbox.markAnswerSeen(me, theirs, NOW);
        assertThat(inbox.countUnreadAnswers(someoneElse)).isEqualTo(1);
        assertThat(inbox.countUnreadAnswers(me)).isZero();
    }

    @Test
    void doesNotMarkAnInquiryWithoutAnAnswer() {
        UUID waiting = insertInquiry(me, "기다리는 문의", NOW);

        inbox.markAnswerSeen(me, waiting, NOW);

        assertThat(inbox.findOwn(me, waiting).orElseThrow().answerSeenAt()).isNull();
    }

    @Test
    void theTableRefusesASeenMarkWithoutAnAnswer() {
        UUID waiting = insertInquiry(me, "기다리는 문의", NOW);

        assertThatThrownBy(() -> jdbc.update("UPDATE inquiries SET answer_seen_at = now() WHERE id = ?", waiting))
                .isInstanceOf(DataIntegrityViolationException.class);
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
    }

    private void answer(UUID inquiryId) {
        jdbc.update(
                "UPDATE inquiries SET answer = '업데이트해 주세요', answered_by = ?, answered_at = ?, status = 'ANSWERED', answered_via = 'CONSOLE'"
                        + " WHERE id = ?",
                adminId,
                Timestamp.from(NOW.plusSeconds(5)),
                inquiryId);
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
