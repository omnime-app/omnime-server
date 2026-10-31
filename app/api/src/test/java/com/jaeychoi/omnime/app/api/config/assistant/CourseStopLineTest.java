package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 코스 한 줄 — 칸이 넷이면 자리 그대로, 아니면 생김새로 가른다(실측 10-31: 칸 하나를 더 붙인 줄을 세 번 거절당했다). */
class CourseStopLineTest {

    @Test
    void fourPartsAreReadByPlace() {
        assertThat(CourseStopLine.of("2026-11-07|12:30|돼지국밥|서면"))
                .isEqualTo(new CourseStopLine("2026-11-07", "12:30", "돼지국밥", "서면"));
        assertThat(CourseStopLine.of("|||경포대")).isEqualTo(new CourseStopLine("", "", "", "경포대"));
        assertThat(CourseStopLine.of("|||경포대").title()).isEqualTo("경포대");
    }

    @Test
    void anExtraBarIsReadByWhatEachPartLooksLike() {
        assertThat(CourseStopLine.of("||||안목 카페")).isEqualTo(new CourseStopLine("", "", "안목 카페", ""));
        assertThat(CourseStopLine.of("|||안목 카페|")).isEqualTo(new CourseStopLine("", "", "안목 카페", ""));
        assertThat(CourseStopLine.of("2026-11-07|||안목 카페|안목"))
                .isEqualTo(new CourseStopLine("2026-11-07", "", "안목 카페", "안목"));
        assertThat(CourseStopLine.of("2026-11-08|10:00|경포대"))
                .isEqualTo(new CourseStopLine("2026-11-08", "10:00", "경포대", ""));
    }

    @Test
    void aBareNameIsAStop() {
        assertThat(CourseStopLine.of("경포대").title()).isEqualTo("경포대");
        assertThat(CourseStopLine.of("||").hasName()).isFalse();
        assertThat(CourseStopLine.of("||").title()).isEmpty();
    }
}
