package com.jaeychoi.omnime.domain.admin.notice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 예약해 둔 글도 열려야 고칠 수 있다. 사용자용 상세가 그것을 숨기는 것과 갈리는 지점이다. */
class GetAdminNoticeTest {

    private static final Instant NOW = Instant.parse("2026-09-06T09:00:00Z");

    private InMemoryAdminNoticeRepository notices;
    private GetAdminNotice getAdminNotice;

    @BeforeEach
    void setUp() {
        notices = new InMemoryAdminNoticeRepository();
        getAdminNotice = new GetAdminNotice(notices);
    }

    @Test
    @DisplayName("아직 발행되지 않은 공지도 열린다")
    void opensANoticeThatIsStillScheduled() {
        UUID scheduled = UUID.randomUUID();
        notices.store(AdminNoticeFixtures.published(scheduled, NOW.plusSeconds(86_400)));

        assertThat(getAdminNotice.byId(scheduled).content()).isEqualTo("오늘 새벽 2시부터 30분간 점검합니다");
    }

    @Test
    void answersNotFoundForANoticeThatIsNotThere() {
        assertThatThrownBy(() -> getAdminNotice.byId(UUID.randomUUID()))
                .isInstanceOf(AdminNoticeNotFoundException.class);
    }
}
