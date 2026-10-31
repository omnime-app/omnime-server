package com.jaeychoi.omnime.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 원장이 막을 수 있는 것은 정확히 이 문자열이 같을 때뿐이다. 그러니 "같은 알림이면 같은 값"과 "다른
 * 알림이면 다른 값"이 이 타입의 전부고, 어느 한쪽이 틀리면 중복이 나가거나 정상 알림이 막힌다.
 */
class NotificationKeyTest {

    private static final UUID SCHEDULE_ID = UUID.fromString("0f5d5b7a-1b2c-4d3e-8f90-a1b2c3d4e5f6");
    private static final Instant OCCURRENCE = Instant.parse("2026-09-10T06:00:00Z");

    /** 모임 알림은 일이 일어난 시각까지 키다 — 같은 사람이 두 번 내보내지면 두 번째도 나가고, 같은 일은 한 번이다. */
    @Test
    void separatesTeamNoticesByWhatHappenedAndWhen() {
        UUID team = UUID.fromString("01960000-0000-7000-8000-000000000001");

        assertThat(NotificationKey.team(team, "member_removed", OCCURRENCE).value())
                .isEqualTo("team:" + team + ":member_removed:2026-09-10T06:00:00Z");
        assertThat(NotificationKey.team(team, "member_removed", Instant.parse("2026-09-10T06:00:00.5Z")))
                .isEqualTo(NotificationKey.team(team, "member_removed", OCCURRENCE));
        assertThat(NotificationKey.team(team, "member_removed", OCCURRENCE.plusSeconds(60)))
                .isNotEqualTo(NotificationKey.team(team, "member_removed", OCCURRENCE));
        assertThat(NotificationKey.teamJoinRequest(team, "approved").value())
                .isEqualTo("team:request:" + team + ":approved");
    }

    @Test
    void buildsTheSameKeyForTheSameNotification() {
        assertThat(NotificationKey.eventReminder(SCHEDULE_ID, OCCURRENCE, 10))
                .isEqualTo(NotificationKey.eventReminder(SCHEDULE_ID, OCCURRENCE, 10));
    }

    /**
     * 같은 순간을 다른 오프셋으로 적은 값이 다른 키가 되면, 서버의 시간대 설정만 달라도 같은 알림이 두
     * 번 나간다. DB가 마이크로초까지 들고 있는 것도 같은 위험이다.
     */
    @Test
    void ignoresTheOffsetAndTheSubSecondPartOfTheSameMoment() {
        Instant sameMomentInSeoul =
                OffsetDateTime.parse("2026-09-10T15:00:00+09:00").toInstant();
        Instant sameMomentWithMicros = Instant.parse("2026-09-10T06:00:00.123456Z");

        assertThat(NotificationKey.eventReminder(SCHEDULE_ID, sameMomentInSeoul, 10))
                .isEqualTo(NotificationKey.eventReminder(SCHEDULE_ID, OCCURRENCE, 10));
        assertThat(NotificationKey.eventReminder(SCHEDULE_ID, sameMomentWithMicros, 10))
                .isEqualTo(NotificationKey.eventReminder(SCHEDULE_ID, OCCURRENCE, 10));
    }

    /** 회차가 키에 들어가야 매일 반복하는 일정의 내일 것이 정상적으로 나간다. */
    @Test
    void separatesOneOccurrenceFromTheNext() {
        assertThat(NotificationKey.eventReminder(SCHEDULE_ID, OCCURRENCE.plusSeconds(86400), 10))
                .isNotEqualTo(NotificationKey.eventReminder(SCHEDULE_ID, OCCURRENCE, 10));
    }

    /** 분이 들어가야 "1시간 전"을 보낸 뒤 "10분 전"이 막히지 않는다. */
    @Test
    void separatesOneReminderFromAnotherOnTheSameOccurrence() {
        assertThat(NotificationKey.eventReminder(SCHEDULE_ID, OCCURRENCE, 60))
                .isNotEqualTo(NotificationKey.eventReminder(SCHEDULE_ID, OCCURRENCE, 10));
    }

    @Test
    void separatesOneScheduleFromAnother() {
        assertThat(NotificationKey.eventReminder(UUID.randomUUID(), OCCURRENCE, 10))
                .isNotEqualTo(NotificationKey.eventReminder(SCHEDULE_ID, OCCURRENCE, 10));
    }

    /** 갈래가 앞에 붙어야 서로 다른 갈래가 우연히 같은 이름을 만들 때 한쪽이 통째로 막히지 않는다. */
    @Test
    void namesTheCategoryItBelongsTo() {
        assertThat(NotificationKey.eventReminder(SCHEDULE_ID, OCCURRENCE, 10).value())
                .startsWith("event_reminder:")
                .contains(SCHEDULE_ID.toString())
                .endsWith(":10");
    }

    /** 시각은 언제나 UTC로 적는다. 로컬 표현이 섞이면 서머타임이 있는 지역에서 한 대에서도 갈린다. */
    @Test
    void writesTheMomentAsUtc() {
        assertThat(NotificationKey.eventReminder(SCHEDULE_ID, OCCURRENCE, 10).value())
                .contains("2026-09-10T06:00:00Z");
    }

    @Test
    void refusesABlankKey() {
        assertThatThrownBy(() -> new NotificationKey(" ")).isInstanceOf(IllegalArgumentException.class);
    }

    /** 같은 캠페인은 한 사람에게 한 통이고 다음 캠페인은 다시 나간다. 다른 갈래와 이름 공간이 겹치지 않는다. */
    @Test
    void keysAMarketingPushByItsCampaign() {
        UUID campaign = UUID.fromString("01928a7b-0000-7000-8000-000000000001");

        assertThat(NotificationKey.marketingCampaign(campaign).value())
                .isEqualTo("marketing:01928a7b-0000-7000-8000-000000000001");
        assertThat(NotificationKey.marketingCampaign(campaign))
                .isNotEqualTo(NotificationKey.marketingCampaign(UUID.randomUUID()));
    }

    /** 근무 종료 알림은 근무마다 한 통, 연장을 지운 소식은 근무 × 사람마다 한 통이다. 두 갈래는 이름 공간이 갈린다. */
    @Test
    void keysTheShiftOvertimeNoticesByTheShift() {
        UUID shift = UUID.fromString("01928a7b-0000-7000-8000-000000000002");
        UUID member = UUID.fromString("01928a7b-0000-7000-8000-000000000003");

        assertThat(NotificationKey.shiftOvertimeAsk(shift).value())
                .isEqualTo("shift_overtime_ask:01928a7b-0000-7000-8000-000000000002");
        assertThat(NotificationKey.shiftOvertimeAsk(shift)).isEqualTo(NotificationKey.shiftOvertimeAsk(shift));
        assertThat(NotificationKey.shiftOvertimeDropped(shift, member).value())
                .isEqualTo("team:shift-overtime-dropped:01928a7b-0000-7000-8000-000000000002"
                        + ":01928a7b-0000-7000-8000-000000000003");
    }
}
