package com.jaeychoi.omnime.domain.admin.notice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.support.common.PageRequest;

/**
 * 콘솔의 목록이 <b>사용자용 목록과 무엇이 다른가</b>를 고정한다 — 발행 여부를 가리지 않는다.
 * 예약해 둔 글이 목록에 없으면 고칠 방법이 없고, 운영자는 "썼는데 왜 안 보이지"에 갇힌다.
 */
class ListAdminNoticesTest {

    private static final Instant NOW = Instant.parse("2026-09-06T09:00:00Z");

    private InMemoryAdminNoticeRepository notices;
    private ListAdminNotices listAdminNotices;

    @BeforeEach
    void setUp() {
        notices = new InMemoryAdminNoticeRepository();
        listAdminNotices = new ListAdminNotices(notices);
    }

    @Test
    @DisplayName("아직 발행되지 않은 공지도 목록에 있다")
    void showsANoticeThatIsStillScheduled() {
        UUID scheduled = UUID.randomUUID();
        notices.store(AdminNoticeFixtures.published(scheduled, NOW.plusSeconds(86_400)));

        assertThat(listAdminNotices.list(new PageRequest(0, 20)).content())
                .singleElement()
                .extracting(AdminNoticeSummary::id)
                .isEqualTo(scheduled);
    }

    /** 페이지 요청은 그대로 흘러간다. 유스케이스가 몰래 고치면 화면이 요청한 쪽과 받은 쪽이 갈린다. */
    @Test
    void passesThePageRequestThrough() {
        listAdminNotices.list(new PageRequest(3, 50));

        assertThat(notices.lastPageRequest()).isEqualTo(new PageRequest(3, 50));
    }

    /**
     * 상한 판정은 {@link PageRequest}가 한다. 컨트롤러가 아니라 여기인 이유는 그것이 원래 도메인
     * 규칙이고, HTTP 경계에 붙이면 같은 규칙이 두 곳에 살기 때문이다.
     */
    @Test
    @DisplayName("상한을 넘는 size는 목록에 닿기 전에 거절된다")
    void refusesAPageSizeBeyondTheCap() {
        assertThatThrownBy(() -> listAdminNotices.list(new PageRequest(0, PageRequest.MAX_SIZE + 1)))
                .isInstanceOf(PageRequest.InvalidPageRequestException.class);

        assertThat(notices.lastPageRequest()).isNull();
    }

    /**
     * <b>목록 한 줄에 본문이 없다.</b> 값이 비었는지가 아니라 <b>실을 자리가 없는지</b>를 본다 —
     * 필드를 더하는 순간 이 시험이 걸린다.
     */
    @Test
    @DisplayName("목록 한 줄에는 본문을 실을 자리가 없다")
    void hasNowhereToPutTheContent() {
        assertThat(AdminNoticeSummary.class.getRecordComponents())
                .extracting(RecordComponent::getName)
                .containsExactly("id", "title", "pinned", "publishedAt", "createdAt");
    }
}
