package com.jaeychoi.omnime.domain.admin.marketing;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 오후 9시~오전 8시. 운영 시간대(Asia/Seoul)와 받는 사람 자신의 시간대 두 겹이다. */
class QuietHoursTest {

    private final QuietHours quietHours = QuietHours.STANDARD;

    @Test
    @DisplayName("서울 기준 20:59와 08:00은 보낼 수 있고 21:00과 07:59는 아니다")
    void locksSendingFromNinePmToEightAmInSeoul() {
        assertThat(quietHours.sendableAt(seoul("2026-10-02T20:59:00"))).isTrue();
        assertThat(quietHours.sendableAt(seoul("2026-10-02T21:00:00"))).isFalse();
        assertThat(quietHours.sendableAt(seoul("2026-10-03T00:30:00"))).isFalse();
        assertThat(quietHours.sendableAt(seoul("2026-10-03T07:59:00"))).isFalse();
        assertThat(quietHours.sendableAt(seoul("2026-10-03T08:00:00"))).isTrue();
    }

    /** 서울의 한낮이 뉴욕에서는 전날 밤 11시다. 운영자가 보낼 수 있어도 그 사람에게는 보내지 않는다. */
    @Test
    @DisplayName("받는 사람의 시간대가 야간이면 서울이 낮이어도 야간이다")
    void judgesTheRecipientByTheirOwnTimezone() {
        Instant seoulNoon = seoul("2026-10-02T12:00:00");

        assertThat(quietHours.isQuietFor(seoulNoon, "Asia/Seoul")).isFalse();
        assertThat(quietHours.isQuietFor(seoulNoon, "America/New_York")).isTrue();
        assertThat(quietHours.isQuietFor(seoulNoon, "Europe/London")).isTrue();
        assertThat(quietHours.isQuietFor(seoul("2026-10-02T18:00:00"), "Europe/London"))
                .as("런던 오전 10시")
                .isFalse();
    }

    @Test
    @DisplayName("읽을 수 없는 시간대는 야간으로 본다")
    void treatsAnUnreadableTimezoneAsQuiet() {
        Instant seoulNoon = seoul("2026-10-02T12:00:00");

        assertThat(quietHours.isQuietFor(seoulNoon, "Mars/Olympus")).isTrue();
        assertThat(quietHours.isQuietFor(seoulNoon, "")).isTrue();
        assertThat(quietHours.isQuietFor(seoulNoon, null)).isTrue();
    }

    private static Instant seoul(String localDateTime) {
        return Instant.parse(localDateTime + "+09:00");
    }
}
