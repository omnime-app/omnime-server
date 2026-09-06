package com.jaeychoi.omnime.infrastructure.persistence.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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

import com.jaeychoi.omnime.domain.admin.notice.AdminNoticeDetail;
import com.jaeychoi.omnime.domain.admin.notice.AdminNoticeRepository;
import com.jaeychoi.omnime.domain.admin.notice.AdminNoticeSummary;
import com.jaeychoi.omnime.domain.admin.notice.NoticeDraft;
import com.jaeychoi.omnime.domain.admin.notice.NoticeEdit;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

/**
 * 콘솔의 공지 어댑터를 <b>실제 Postgres에</b> 걸어 본다. 손으로 쓴 SQL이라 JPA가 검증해 주지 않고,
 * 컬럼 이름 하나가 틀리면 컴파일은 통과하고 운영에서 화면을 열 때 처음 터진다.
 *
 * <p>여기서 못 박는 것은 셋이다 — <b>발행 여부로 거르지 않는 것</b>(사용자용 어댑터와 갈리는 지점),
 * <b>{@code COALESCE} 수정이 준 칸만 바꾸는 것</b>, 그리고 <b>{@code false}가 "안 보냈다"로 먹히지
 * 않는 것</b>. 마지막 하나가 {@code COALESCE}의 함정이라 특히 따로 본다.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class AdminNoticeBoundaryTest {

    private static final Instant NOW = Instant.parse("2026-09-06T00:00:00Z");

    private static final Instant TOMORROW = NOW.plusSeconds(86_400);

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private AdminNoticeRepository notices;

    @BeforeEach
    void setUp() {
        notices = new JdbcAdminNoticeRepository(jdbc);
        jdbc.update("DELETE FROM notices");
    }

    /**
     * <b>예약해 둔 공지도 목록에 있다.</b> 사용자용 조회는 {@code published_at <= now}로 거르지만
     * 여기는 거르지 않는다 — 목록에 없으면 고칠 방법도 없다.
     */
    @Test
    @DisplayName("발행 여부를 가리지 않는다")
    void doesNotFilterByPublication() {
        UUID published = insertNotice("발행된 공지", false, NOW.minusSeconds(60));
        UUID scheduled = insertNotice("예약된 공지", false, TOMORROW);

        PageResult<AdminNoticeSummary> page = notices.findPage(new PageRequest(0, 20));

        assertThat(idsOf(page)).containsExactlyInAnyOrder(published, scheduled);
        assertThat(page.totalElements()).isEqualTo(2);
    }

    /** 정렬 축의 우선순위. 고정이 발행일보다 앞선다 — 오래된 고정 공지가 방금 올린 공지 위에 있다. */
    @Test
    @DisplayName("고정이 발행일보다 앞선다")
    void putsAPinnedNoticeAheadOfANewerUnpinnedOne() {
        UUID pinnedLongAgo = insertNotice("고정 공지", true, NOW.minusSeconds(86_400));
        UUID freshlyPublished = insertNotice("새 공지", false, NOW);

        assertThat(idsOf(notices.findPage(new PageRequest(0, 20)))).containsExactly(pinnedLongAgo, freshlyPublished);
    }

    /**
     * 발행 시각이 완전히 같은 공지들을 한 건씩 넘겨 본다. 정렬 키에 {@code id}가 함께 들어 있지
     * 않으면 같은 값끼리의 순서를 SQL이 정해 주지 않아, 어떤 공지는 두 페이지에 나오고 어떤 공지는
     * 어느 페이지에도 나오지 않는다.
     */
    @Test
    @DisplayName("같은 발행 시각을 한 건씩 넘겨도 빠짐도 겹침도 없다")
    void coversEveryNoticeExactlyOnceWhenPagingThroughTheSamePublishedAt() {
        List<UUID> stored = List.of(
                insertNotice("동시 발행 1", false, NOW),
                insertNotice("동시 발행 2", false, NOW),
                insertNotice("동시 발행 3", false, NOW));

        List<UUID> paged = new ArrayList<>();
        for (int page = 0; page < stored.size(); page++) {
            paged.addAll(idsOf(notices.findPage(new PageRequest(page, 1))));
        }

        assertThat(paged).containsExactlyInAnyOrderElementsOf(stored).doesNotHaveDuplicates();
    }

    /** 마지막 페이지를 넘겨도 예외가 아니라 빈 목록이다. 요청한 페이지·크기와 총계는 그대로 돌아온다. */
    @Test
    void answersAnEmptyPagePastTheEndWithTheRequestedPageAndSize() {
        insertNotice("공지 1", false, NOW);
        insertNotice("공지 2", false, NOW.minusSeconds(60));

        PageResult<AdminNoticeSummary> pastTheEnd = notices.findPage(new PageRequest(5, 2));

        assertThat(pastTheEnd.content()).isEmpty();
        assertThat(pastTheEnd.page()).isEqualTo(5);
        assertThat(pastTheEnd.size()).isEqualTo(2);
        assertThat(pastTheEnd.totalElements()).isEqualTo(2);
    }

    /** 쓰기가 저장된 행을 그대로 돌려준다. {@code created_at}은 표가 채우므로 읽어 오지 않으면 비어 나간다. */
    @Test
    @DisplayName("쓰기는 표가 채운 created_at까지 실어 돌려준다")
    void insertReturnsTheStoredRow() {
        UUID id = UUID.randomUUID();

        AdminNoticeDetail written = notices.insert(id, new NoticeDraft("예약 공지", "내일 올라간다", true, TOMORROW));

        assertThat(written)
                .extracting(
                        AdminNoticeDetail::id,
                        AdminNoticeDetail::title,
                        AdminNoticeDetail::content,
                        AdminNoticeDetail::pinned,
                        AdminNoticeDetail::publishedAt)
                .containsExactly(id, "예약 공지", "내일 올라간다", true, TOMORROW);
        assertThat(written.createdAt()).isNotNull();
    }

    /** 준 칸만 바꾼다. 읽고-고치고-쓰지 않는 이유는 그 사이 다른 관리자의 수정을 되돌리기 때문이다. */
    @Test
    @DisplayName("보내지 않은 칸은 그대로 둔다")
    void updateChangesOnlyTheFieldsThatWereSent() {
        UUID id = insertNotice("원래 제목", false, NOW);

        AdminNoticeDetail updated =
                notices.update(id, new NoticeEdit("고친 제목", null, null, null)).orElseThrow();

        assertThat(updated)
                .extracting(
                        AdminNoticeDetail::title,
                        AdminNoticeDetail::content,
                        AdminNoticeDetail::pinned,
                        AdminNoticeDetail::publishedAt)
                .containsExactly("고친 제목", "본문", false, NOW);
    }

    /**
     * <b>{@code COALESCE}의 함정.</b> {@code false}는 "안 보냈다"가 아니라 값이다. SQL이 그 둘을
     * 가르지 못하면 고정을 내리는 수정만 조용히 먹히지 않아, 운영자는 저장을 누르고도 공지가 계속
     * 맨 위에 있는 것을 본다.
     */
    @Test
    @DisplayName("pinned를 false로 내리는 수정이 먹힌다")
    void unpinsWhenPinnedIsSentAsFalse() {
        UUID id = insertNotice("고정 공지", true, NOW);

        assertThat(notices.update(id, new NoticeEdit(null, null, false, null))
                        .orElseThrow()
                        .pinned())
                .isFalse();
    }

    /** 발행 시각만 뒤로 미는 수정. 예약을 미루는 것이 편집의 흔한 쓰임이라 따로 본다. */
    @Test
    void movesThePublicationTimeOnItsOwn() {
        UUID id = insertNotice("예약 공지", false, NOW);

        AdminNoticeDetail updated =
                notices.update(id, new NoticeEdit(null, null, null, TOMORROW)).orElseThrow();

        assertThat(updated.publishedAt()).isEqualTo(TOMORROW);
        assertThat(updated.title()).isEqualTo("예약 공지");
    }

    /** 없는 공지의 수정은 빈 값이다. 여기서 갈라야 위쪽이 404로 답할 수 있다. */
    @Test
    void updatesNothingForANoticeThatIsNotThere() {
        assertThat(notices.update(UUID.randomUUID(), new NoticeEdit("고친 제목", null, null, null)))
                .isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notices", Long.class))
                .isZero();
    }

    @Test
    void findsNothingForANoticeThatIsNotThere() {
        assertThat(notices.findDetail(UUID.randomUUID())).isEmpty();
    }

    /** 지워진 행이 있었는지로 갈린다. 두 번째 삭제가 참이면 없는 것을 지운 요청이 성공으로 답한다. */
    @Test
    @DisplayName("삭제는 한 번만 참이다")
    void deletesOnlyOnce() {
        UUID id = insertNotice("지울 공지", false, NOW);

        assertThat(notices.deleteById(id)).isTrue();
        assertThat(notices.deleteById(id)).isFalse();
        assertThat(notices.findDetail(id)).isEmpty();
    }

    /**
     * 제목 상한은 표의 것이다({@code VARCHAR(200)}). 표가 거절하는 값은 500으로 나가므로 HTTP 경계가
     * 먼저 400으로 가르는데, 그 상한이 어디서 온 것인지를 여기서 못 박는다.
     */
    @Test
    @DisplayName("200자를 넘는 제목은 표가 거절한다")
    void refusesATitleLongerThanTheColumn() {
        assertThatThrownBy(() -> notices.insert(UUID.randomUUID(), new NoticeDraft("가".repeat(201), "본문", false, NOW)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static List<UUID> idsOf(PageResult<AdminNoticeSummary> page) {
        return page.content().stream().map(AdminNoticeSummary::id).toList();
    }

    private UUID insertNotice(String title, boolean pinned, Instant publishedAt) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO notices (id, title, content, pinned, published_at)
                VALUES (?, ?, '본문', ?, ?)
                """,
                id,
                title,
                pinned,
                Timestamp.from(publishedAt));
        return id;
    }
}
