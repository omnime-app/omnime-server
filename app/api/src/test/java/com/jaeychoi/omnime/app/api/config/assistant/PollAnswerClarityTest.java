package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollUnit;

/** 말을 조율 칸으로 옮긴 것이 흐릿한가 — 요일이 후보 여럿에 걸림, 때의 경계 없음, 말한 때 일부가 후보 밖. */
class PollAnswerClarityTest {
    /** 금 11/6, 토 11/7, 일 11/8, 토 11/14, 일 11/15. */
    private static final List<LocalDate> TWO_WEEKENDS = List.of(
            LocalDate.of(2026, 11, 6),
            LocalDate.of(2026, 11, 7),
            LocalDate.of(2026, 11, 8),
            LocalDate.of(2026, 11, 14),
            LocalDate.of(2026, 11, 15));

    private static final List<LocalDate> ONE_WEEKEND =
            List.of(LocalDate.of(2026, 11, 6), LocalDate.of(2026, 11, 7), LocalDate.of(2026, 11, 8));

    @Test
    void aWeekdayThatHitsSeveralCandidatesIsUnclear() {
        assertThat(PollAnswerClarity.unclear("토요일 돼", TWO_WEEKENDS, TimePollUnit.DAY, 0))
                .isTrue();
        assertThat(PollAnswerClarity.unclear("토욜은 괜찮아", TWO_WEEKENDS, TimePollUnit.DAY, 0))
                .isTrue();
        assertThat(PollAnswerClarity.unclear("주말 다 돼", TWO_WEEKENDS, TimePollUnit.DAY, 0))
                .isTrue();
        assertThat(PollAnswerClarity.unclear("금요일 돼", TWO_WEEKENDS, TimePollUnit.DAY, 0))
                .as("금요일은 하나다")
                .isFalse();
        assertThat(PollAnswerClarity.unclear("토요일 돼", ONE_WEEKEND, TimePollUnit.DAY, 0))
                .isFalse();
        assertThat(PollAnswerClarity.unclear("주말 다 돼", ONE_WEEKEND, TimePollUnit.DAY, 0))
                .isFalse();
    }

    @Test
    void aDateOrWeekPinsTheWeekday() {
        assertThat(PollAnswerClarity.unclear("7일 토요일 돼", TWO_WEEKENDS, TimePollUnit.DAY, 0))
                .isFalse();
        assertThat(PollAnswerClarity.unclear("11/14 토요일", TWO_WEEKENDS, TimePollUnit.DAY, 0))
                .isFalse();
        assertThat(PollAnswerClarity.unclear("이번 주 토요일 돼", TWO_WEEKENDS, TimePollUnit.DAY, 0))
                .isFalse();
        assertThat(PollAnswerClarity.unclear("다음 주 일요일", TWO_WEEKENDS, TimePollUnit.DAY, 0))
                .isFalse();
    }

    @Test
    void aPartOfTheDayWithoutAnHourIsUnclearForATimePoll() {
        assertThat(PollAnswerClarity.unclear("금요일 오후 돼", ONE_WEEKEND, TimePollUnit.TIME, 0))
                .isTrue();
        assertThat(PollAnswerClarity.unclear("금요일 저녁", ONE_WEEKEND, TimePollUnit.TIME, 0))
                .isTrue();
        assertThat(PollAnswerClarity.unclear("금요일 오후 3시부터", ONE_WEEKEND, TimePollUnit.TIME, 0))
                .isFalse();
        assertThat(PollAnswerClarity.unclear("금요일 19:00~21:00", ONE_WEEKEND, TimePollUnit.TIME, 0))
                .isFalse();
        assertThat(PollAnswerClarity.unclear("금요일 오후 돼", ONE_WEEKEND, TimePollUnit.DAY, 0))
                .as("하루 종일 조율에는 때가 없다")
                .isFalse();
    }

    /** 앞 턴의 "토요일 돼"로 지은 답 — 이번 턴의 말("응 보내 줘")이 어느 토요일인지 받쳐 주지 않는다. */
    @Test
    void pickingSomeOfAWeekdayIsUnclearUnlessThisTurnPinsTheDay() {
        assertThat(slots("응 보내 줘", "2026-11-07")).isTrue();
        assertThat(slots("응 7일로", "2026-11-07")).isFalse();
        assertThat(slots("11/14 돼", "2026-11-14")).isFalse();
        assertThat(slots("6~8일 돼", "2026-11-06", "2026-11-07", "2026-11-08")).isFalse();
        assertThat(slots("이번 주 토요일", "2026-11-07")).isFalse();
        assertThat(slots("3시에 보내 줘", "2026-11-07")).as("시각의 숫자는 날이 아니다").isTrue();
    }

    @Test
    void pickingEveryCandidateOfAWeekdayLeavesNothingToChoose() {
        assertThat(slots("다 돼", "2026-11-06", "2026-11-07", "2026-11-08", "2026-11-14", "2026-11-15"))
                .isFalse();
        assertThat(slots("응", "2026-11-06")).as("금요일은 하나다").isFalse();
    }

    /** 시간대 조율 — 창은 09:00~22:00. */
    @Test
    void aTimeChunkCutByTheWindowOrWithoutAnHourSaidIsUnclear() {
        assertThat(timeSlots("금요일 8시부터 12시까지", "2026-11-06T08:00/12:00"))
                .as("창 밖으로 걸쳐 잘린다")
                .isTrue();
        assertThat(timeSlots("금요일 9시 15분부터", "2026-11-06T09:15/12:00"))
                .as("칸 경계에 맞지 않아 잘린다")
                .isTrue();
        assertThat(timeSlots("응 그걸로", "2026-11-06T14:00/18:00"))
                .as("몇 시인지는 앞 턴에서 왔다")
                .isTrue();
        assertThat(timeSlots("금요일 2시부터 6시", "2026-11-06T14:00/18:00")).isFalse();
        assertThat(timeSlots("금요일 다 돼", "2026-11-06T09:00/22:00")).as("하루 창 전체").isFalse();
    }

    private static boolean slots(String said, String... days) {
        return PollAnswerClarity.slotsUnclear(said, List.of(days), TWO_WEEKENDS, TimePollUnit.DAY, null, null);
    }

    private static boolean timeSlots(String said, String... chunks) {
        return PollAnswerClarity.slotsUnclear(
                said, List.of(chunks), TWO_WEEKENDS, TimePollUnit.TIME, LocalTime.of(9, 0), LocalTime.of(22, 0));
    }

    @Test
    void aSaidTimeThatIsNotACandidateIsUnclear() {
        assertThat(PollAnswerClarity.unclear("6일이랑 9일", ONE_WEEKEND, TimePollUnit.DAY, 1))
                .isTrue();
    }
}
