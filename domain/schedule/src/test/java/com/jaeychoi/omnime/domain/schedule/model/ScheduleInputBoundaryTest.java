package com.jaeychoi.omnime.domain.schedule.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidAnniversarySinceYearException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleColorException;

/**
 * 경계값 시험(2026-09-23)에서 걸린 입력. 전에는 DB 제약까지 가서 409가 되거나(처음 해) 그대로 저장됐다(색).
 */
class ScheduleInputBoundaryTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-24T00:00:00+09:00");

    @Test
    void refusesASinceYearOutsideWhatTheDatabaseHolds() {
        assertThatThrownBy(() -> Schedule.create(USER_ID, anniversary(0)))
                .isInstanceOf(InvalidAnniversarySinceYearException.class);
        assertThatThrownBy(() -> Schedule.create(USER_ID, anniversary(3000)))
                .isInstanceOf(InvalidAnniversarySinceYearException.class);
    }

    @Test
    void acceptsTheEdgesOfTheSinceYearRange() {
        assertThat(Schedule.create(USER_ID, anniversary(1900)).anniversarySinceYear())
                .isEqualTo(1900);
        assertThat(Schedule.create(USER_ID, anniversary(2999)).anniversarySinceYear())
                .isEqualTo(2999);
    }

    @Test
    void refusesAColorThatIsNotHex() {
        assertThatThrownBy(() -> withColor("rainbow")).isInstanceOf(InvalidScheduleColorException.class);
        assertThatThrownBy(() -> withColor("#GGGGGG")).isInstanceOf(InvalidScheduleColorException.class);
    }

    /** 빈 색은 "색 없음"이다. 앱은 늘 비워 보낸다. */
    @Test
    void readsABlankColorAsNone() {
        assertThat(withColor("  ").color()).isNull();
        assertThat(withColor("#21B273").color()).isEqualTo("#21B273");
    }

    private static NewSchedule anniversary(int sinceYear) {
        return new NewSchedule(
                "생일",
                null,
                START_AT,
                null,
                true,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.YEARLY,
                null,
                null,
                List.of(),
                sinceYear,
                List.of());
    }

    private static NewSchedule withColor(String color) {
        return new NewSchedule(
                "회의", null, START_AT, START_AT.plusHours(1), false, "Asia/Seoul", null, color, List.of());
    }
}
