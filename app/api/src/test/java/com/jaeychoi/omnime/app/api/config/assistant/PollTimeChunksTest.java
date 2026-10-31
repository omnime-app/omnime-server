package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollUnit;

/** 조율 답의 때 — 끝에 날을 붙여도 같은 칸이다(실측 10-31: "2026-11-07T19:00/2026-11-07T21:00"을 거절당하고 "등록하지 못했어요"로 끝났다). */
class PollTimeChunksTest {
    private static final LocalDate SAT = LocalDate.of(2026, 11, 7);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Test
    void anEndWithTheDayIsTheSameAsAnEndWithOnlyTheTime() {
        assertThat(cells("2026-11-07T19:00/2026-11-07T21:00"))
                .isEqualTo(cells("2026-11-07T19:00/21:00"))
                .isNotEmpty();
    }

    @Test
    void theClarityCheckReadsTheSameEnd() {
        assertThat(PollAnswerClarity.slotsUnclear(
                        "11월 7일 저녁 7시부터 9시까지 돼",
                        List.of("2026-11-07T19:00/2026-11-07T21:00"),
                        List.of(SAT),
                        TimePollUnit.TIME,
                        LocalTime.of(18, 0),
                        LocalTime.of(22, 0)))
                .isFalse();
    }

    private static List<TimePollCell> cells(String chunk) {
        return ProposeTimePollTool.cellsOf(
                List.of(chunk), TimePollUnit.TIME, List.of(SAT), LocalTime.of(18, 0), LocalTime.of(22, 0), SEOUL);
    }
}
