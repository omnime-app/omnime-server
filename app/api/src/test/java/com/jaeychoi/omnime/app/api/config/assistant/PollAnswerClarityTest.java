package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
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

    @Test
    void aSaidTimeThatIsNotACandidateIsUnclear() {
        assertThat(PollAnswerClarity.unclear("6일이랑 9일", ONE_WEEKEND, TimePollUnit.DAY, 1))
                .isTrue();
    }
}
