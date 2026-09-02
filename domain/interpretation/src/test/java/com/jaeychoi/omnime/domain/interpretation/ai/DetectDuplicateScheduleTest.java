package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 같은 방에 같은 공지가 두 번 올라온 것을 알아본다.
 *
 * <p>생성은 대상 찾기를 건너뛰므로, 이 판정이 없으면 다시 올린 공지가 <b>무조건</b> 일정을 하나 더
 * 만든다. 잡아 낸 뒤에 하는 일은 버리는 것이 아니라 사용자에게 묻는 것이다 — 진짜로 다른 일정이었을
 * 때 조용히 사라지면 그런 일이 있었다는 것조차 알 수 없다.
 */
class DetectDuplicateScheduleTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime THREE = OffsetDateTime.parse("2026-09-10T15:00:00+09:00");
    private static final String SLACK = "slack";
    private static final String TEAM = "C-TEAM";

    @Test
    void spotsTheSameNoticePostedTwiceInOneRoom() {
        assertThat(detector(schedule(THREE, SLACK, TEAM)).alreadyOnTheCalendar(USER_ID, from(SLACK, TEAM), THREE))
                .isTrue();
    }

    /** 다시 올린 공지는 시각을 똑같이 되뇌지 않는다. "3시"와 "오후 3시쯤"이 몇 분 어긋나게 읽힌다. */
    @Test
    void allowsForTheNoticeRestatingTheTimeSlightlyDifferently() {
        assertThat(detector(schedule(THREE.plusMinutes(5), SLACK, TEAM))
                        .alreadyOnTheCalendar(USER_ID, from(SLACK, TEAM), THREE))
                .isTrue();
    }

    /** 창 밖은 다른 일정이다. 넓히면 같은 방에 연달아 잡힌 회의가 서로를 중복으로 본다. */
    @Test
    void leavesTheNextMeetingInTheSameRoomAlone() {
        assertThat(detector(schedule(THREE.plusMinutes(30), SLACK, TEAM))
                        .alreadyOnTheCalendar(USER_ID, from(SLACK, TEAM), THREE))
                .isFalse();
    }

    /**
     * <b>방까지 같아야 한다.</b> 제공자만 맞은 것은 다른 방의 남의 일정이고, 그것을 중복이라고 하면
     * 사용자는 잡히지도 않은 일정 때문에 확인을 받는다. 방을 알기 전에 이 기능을 만들 수 없었던
     * 이유가 이것이다.
     */
    @Test
    void doesNotConfuseAnotherRoomOnTheSameProvider() {
        assertThat(detector(schedule(THREE, SLACK, "C-CLUB")).alreadyOnTheCalendar(USER_ID, from(SLACK, TEAM), THREE))
                .isFalse();
    }

    @Test
    void doesNotConfuseTheSameRoomNameOnAnotherProvider() {
        assertThat(detector(schedule(THREE, "discord", TEAM)).alreadyOnTheCalendar(USER_ID, from(SLACK, TEAM), THREE))
                .isFalse();
    }

    /**
     * 방을 모르면 판정하지 않는다. 공유하기와 앱 안 입력에는 방이 없고, 그때 "같은 시각의 다른 일정"은
     * 중복이 아니라 사용자가 그 시각에 잡아 둔 다른 일정이다.
     */
    @Test
    void doesNotJudgeWhatCameInWithoutARoom() {
        DetectDuplicateSchedule detector = detector(schedule(THREE, SLACK, TEAM));

        assertThat(detector.alreadyOnTheCalendar(USER_ID, InterpretationOrigin.direct(), THREE))
                .isFalse();
        assertThat(detector.alreadyOnTheCalendar(USER_ID, from(InterpretationSource.SHARE, null), THREE))
                .isFalse();
        assertThat(detector.alreadyOnTheCalendar(USER_ID, from(SLACK, null), THREE))
                .isFalse();
    }

    /** 방 컬럼이 생기기 전에 쌓인 일정은 방을 모른다. 모르는 것을 같은 방이라고 하지 않는다. */
    @Test
    void doesNotMatchAScheduleSavedBeforeTheRoomWasKnown() {
        assertThat(detector(schedule(THREE, SLACK, null)).alreadyOnTheCalendar(USER_ID, from(SLACK, TEAM), THREE))
                .isFalse();
    }

    /** 시각이 없는 초안은 잴 것이 없다. 생성 초안은 시작 시각이 있어야 제안이 되지만 여기서도 막는다. */
    @Test
    void doesNotJudgeADraftWithoutAStartTime() {
        assertThat(detector(schedule(THREE, SLACK, TEAM)).alreadyOnTheCalendar(USER_ID, from(SLACK, TEAM), null))
                .isFalse();
    }

    @Test
    void findsNothingOnAnEmptyCalendar() {
        assertThat(detector().alreadyOnTheCalendar(USER_ID, from(SLACK, TEAM), THREE))
                .isFalse();
    }

    private static InterpretationOrigin from(String platform, String room) {
        return InterpretationOrigin.of(platform, room);
    }

    private static ScheduleTargetCandidate schedule(OffsetDateTime startAt, String platform, String room) {
        return new ScheduleTargetCandidate(
                UUID.randomUUID(), "회의", null, startAt, InterpretationOrigin.of(platform, room), false);
    }

    /** 진짜 조회처럼 <b>기간으로 먼저 거른다.</b> 창이 실제로 일하는지가 여기서 확인된다. */
    private static DetectDuplicateSchedule detector(ScheduleTargetCandidate... onTheCalendar) {
        ScheduleTargetFinder finder = (userId, reference, limit) -> List.of(onTheCalendar).stream()
                .filter(candidate -> !candidate.startAt().isBefore(reference.from()))
                .filter(candidate -> candidate.startAt().isBefore(reference.to()))
                .limit(limit)
                .toList();
        return new DetectDuplicateSchedule(Duration.ofMinutes(10), finder, 10);
    }
}
