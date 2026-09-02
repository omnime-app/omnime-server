package com.jaeychoi.omnime.infrastructure.persistence.notice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.notice.NoticeRepository;
import com.jaeychoi.omnime.domain.notice.NoticeSummary;
import com.jaeychoi.omnime.domain.notice.PageRequest;
import com.jaeychoi.omnime.domain.notice.PageResult;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 공지 조회의 <b>게시 시각 경계</b>와 <b>페이지 경계</b>를 실제 Postgres에 걸어 고정한다.
 *
 * <p>이 클래스가 있는 이유는 같은 성질의 결함이 이미 한 번 났기 때문이다. 겹침 판정에 strict
 * {@code >}를 써서 <b>경계에 정확히 걸친 행이 전부 누락됐다</b> — 오늘 00:00에 시작하는 종일 일정이
 * "오늘 일정"에서 통째로 빠졌다. 공지의 발행 판정도 같은 모양의 한쪽 열린 범위이고, 발행 예약은 대개
 * 정각으로 잡히므로 등호 하나가 "예약한 그 순간에 안 보이는 공지"가 된다.
 *
 * <p>범위의 반대쪽 끝은 없다. 스키마에 게시 종료 컬럼이 없어({@code notices}는 {@code published_at}
 * 하나만 갖는다) 공지는 한 번 발행되면 내려가지 않는다 — 열린 게시 기간이 예외가 아니라 유일한
 * 형태다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class NoticeBoundaryTest {

    /** 발행 판정의 기준 시각. 예약 발행이 정각으로 잡히는 상황을 흉내 내려고 정각으로 둔다. */
    private static final Instant NOW = Instant.parse("2026-09-02T00:00:00Z");

    private static final long ONE_MICROSECOND = 1_000L;

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresImage.NAME);

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.locations", MigrationLocations::property);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    private NoticeJpaRepository noticeJpaRepository;

    @Autowired
    private EntityManager entityManager;

    private NoticeRepository notices;

    @BeforeEach
    void setUp() {
        notices = new JpaNoticeRepository(noticeJpaRepository);
    }

    /**
     * 발행 시각이 <b>정확히</b> 조회 시각인 공지. 예약 발행은 정각으로 잡히고 목록도 그 정각에 열리므로
     * 이 등호 하나가 "예약한 순간에는 안 보이는 공지"를 만든다.
     */
    @Test
    void showsANoticeWhosePublishedAtIsExactlyNow() {
        UUID onTheDot = insertNotice("정각 발행", false, NOW);

        assertThat(idsOf(notices.findPublished(new PageRequest(0, 20), NOW))).containsExactly(onTheDot);
    }

    /** 반대쪽으로 넓히지는 않는다. 1마이크로초 뒤에 열리는 공지는 아직 발행된 것이 아니다. */
    @Test
    void hidesANoticeThatOpensOneMicrosecondAfterNow() {
        insertNotice("예약 발행", false, NOW.plusNanos(ONE_MICROSECOND));

        assertThat(notices.findPublished(new PageRequest(0, 20), NOW).content()).isEmpty();
    }

    /** 상세도 목록과 같은 경계를 써야 한다. 목록에 뜬 공지를 눌렀을 때 없다고 하면 안 된다. */
    @Test
    void opensTheDetailOfANoticeWhosePublishedAtIsExactlyNow() {
        UUID onTheDot = insertNotice("정각 발행", false, NOW);

        assertThat(notices.findPublishedById(onTheDot, NOW)).isPresent();
    }

    /** 예약된 공지는 id를 알아도 상세로 새어 나가지 않는다. */
    @Test
    void keepsTheDetailOfANoticeThatOpensOneMicrosecondAfterNowHidden() {
        UUID scheduled = insertNotice("예약 발행", false, NOW.plusNanos(ONE_MICROSECOND));

        assertThat(notices.findPublishedById(scheduled, NOW)).isEmpty();
    }

    /**
     * 총계에도 같은 조건이 걸려야 한다. 목록과 총계가 서로 다른 조건을 보면 앱은 있지도 않은 다음
     * 페이지를 계속 부른다.
     */
    @Test
    void countsOnlyThePublishedOnesInTheTotal() {
        insertNotice("발행 1", false, NOW.minusSeconds(60));
        insertNotice("발행 2", false, NOW);
        insertNotice("예약 1", false, NOW.plusNanos(ONE_MICROSECOND));
        insertNotice("예약 2", false, NOW.plusSeconds(60));

        assertThat(notices.findPublished(new PageRequest(0, 20), NOW).totalElements())
                .isEqualTo(2);
    }

    /** 마지막 페이지를 넘겨도 예외가 아니라 빈 목록이다. 요청한 페이지·크기는 그대로 되돌아온다. */
    @Test
    void answersAnEmptyPagePastTheEndWithTheRequestedPageAndSize() {
        insertNotice("발행 1", false, NOW.minusSeconds(30));
        insertNotice("발행 2", false, NOW.minusSeconds(20));
        insertNotice("발행 3", false, NOW.minusSeconds(10));

        PageResult<NoticeSummary> pastTheEnd = notices.findPublished(new PageRequest(5, 2), NOW);

        assertThat(pastTheEnd.content()).isEmpty();
        assertThat(pastTheEnd.page()).isEqualTo(5);
        assertThat(pastTheEnd.size()).isEqualTo(2);
        assertThat(pastTheEnd.totalElements()).isEqualTo(3);
    }

    /** 전부 예약 상태면 첫 페이지도 비어 있고 총계는 0이다. */
    @Test
    void answersAnEmptyFirstPageWhileEveryNoticeIsStillScheduled() {
        insertNotice("예약 1", false, NOW.plusNanos(ONE_MICROSECOND));
        insertNotice("예약 2", true, NOW.plusSeconds(60));

        PageResult<NoticeSummary> firstPage = notices.findPublished(new PageRequest(0, 20), NOW);

        assertThat(firstPage.content()).isEmpty();
        assertThat(firstPage.totalElements()).isZero();
    }

    /** 정렬 축의 우선순위. 고정이 발행일보다 앞선다 — 그래서 오래된 고정 공지가 방금 올린 공지 위에 있다. */
    @Test
    void putsAPinnedNoticeAheadOfANewerUnpinnedOne() {
        UUID pinnedLongAgo = insertNotice("고정 공지", true, NOW.minusSeconds(86_400));
        UUID freshlyPublished = insertNotice("새 공지", false, NOW);

        assertThat(idsOf(notices.findPublished(new PageRequest(0, 20), NOW)))
                .containsExactly(pinnedLongAgo, freshlyPublished);
    }

    /**
     * 발행 시각이 완전히 같은 공지들을 한 건씩 넘겨 본다. 정렬 키가 {@code (pinned, published_at)}
     * 뿐이라 같은 값끼리의 순서는 SQL이 정해 주지 않는데, 페이지마다 순서가 달라지면 어떤 공지는 두
     * 페이지에 나오고 어떤 공지는 어느 페이지에도 나오지 않는다.
     */
    @Test
    void coversEveryNoticeExactlyOnceWhenPagingOneByOneThroughTheSamePublishedAt() {
        List<UUID> published = List.of(
                insertNotice("동시 발행 1", false, NOW.minusSeconds(60)),
                insertNotice("동시 발행 2", false, NOW.minusSeconds(60)),
                insertNotice("동시 발행 3", false, NOW.minusSeconds(60)));

        List<UUID> paged = new ArrayList<>();
        for (int page = 0; page < published.size(); page++) {
            paged.addAll(idsOf(notices.findPublished(new PageRequest(page, 1), NOW)));
        }

        assertThat(paged).containsExactlyInAnyOrderElementsOf(published);
    }

    /**
     * {@code timestamptz}는 마이크로초까지만 적는다. 발행 시각을 {@link Instant}(나노초)로 받는 쪽에서
     * 보면 마이크로초 미만의 예약은 없는 것과 같다 — 인메모리 구현이라면 "아직 아니다"로 갈리는
     * 자리다.
     */
    @Test
    void dropsSubMicrosecondPrecisionFromThePublicationTime() {
        UUID justAfterNow = insertNotice("나노초 예약", false, NOW.plusNanos(499));

        assertThat(notices.findPublished(new PageRequest(0, 20), NOW).content())
                .singleElement()
                .extracting(NoticeSummary::id, NoticeSummary::publishedAt)
                .containsExactly(justAfterNow, NOW);
    }

    private static List<UUID> idsOf(PageResult<NoticeSummary> page) {
        return page.content().stream().map(NoticeSummary::id).toList();
    }

    private UUID insertNotice(String title, boolean pinned, Instant publishedAt) {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO notices (id, title, content, pinned, published_at)
                        VALUES (:id, :title, :content, :pinned, :publishedAt)
                        """)
                .setParameter("id", id)
                .setParameter("title", title)
                .setParameter("content", "본문")
                .setParameter("pinned", pinned)
                .setParameter("publishedAt", publishedAt)
                .executeUpdate();
        return id;
    }
}
