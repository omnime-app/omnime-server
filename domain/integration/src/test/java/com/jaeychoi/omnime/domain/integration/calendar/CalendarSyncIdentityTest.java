package com.jaeychoi.omnime.domain.integration.calendar;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 캘린더 이름의 표시는 기기마다, 서버 배포마다 같아야 한다. 바뀌면 같은 계정의 기기가 iCloud에 남은 자기 캘린더를 남의 것으로
 * 보고 새 캘린더를 만들어 미러가 두 벌이 된다. 그래서 값을 고정해 둔다.
 */
class CalendarSyncIdentityTest {

    @Test
    void labelIsTheFirstThreeBytesOfTheSecretKeyedHmacInUpperHex() {
        assertThat(new CalendarSyncIdentity(UUID.randomUUID(), "test-secret").calendarLabel())
                .isEqualTo("C517A3");
        assertThat(new CalendarSyncIdentity(UUID.randomUUID(), "b21uaW1lLXNlY3JldA").calendarLabel())
                .isEqualTo("3AFA18");
    }

    /** 계정 id가 아니라 비밀값에서 만든다. 계정 id로 표시를 짐작할 수 있으면 다른 자리에 보인 계정 id와 이어 붙일 수 있다. */
    @Test
    void labelDependsOnTheSecretNotOnTheAccountId() {
        UUID userId = UUID.randomUUID();

        assertThat(new CalendarSyncIdentity(userId, "test-secret").calendarLabel())
                .isEqualTo(new CalendarSyncIdentity(UUID.randomUUID(), "test-secret").calendarLabel())
                .isNotEqualTo(new CalendarSyncIdentity(userId, "other-secret").calendarLabel());
    }
}
