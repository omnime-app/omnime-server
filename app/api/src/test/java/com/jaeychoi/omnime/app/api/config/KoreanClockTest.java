package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import java.time.ZonedDateTime;

import org.junit.jupiter.api.Test;

/** 알림 본문의 시각 — 소리 내어 읽는 12시간제. */
class KoreanClockTest {

    @Test
    void writesOnlyTheHourOnTheHourAndAddsMinutesOtherwise() {
        assertThat(KoreanClock.time(LocalTime.of(15, 0))).isEqualTo("오후 3시");
        assertThat(KoreanClock.time(LocalTime.of(15, 30))).isEqualTo("오후 3시 30분");
        assertThat(KoreanClock.time(LocalTime.of(9, 5))).isEqualTo("오전 9시 5분");
    }

    /** 정오는 오후 12시, 자정은 오전 12시다 — 0시라고 쓰지 않는다. */
    @Test
    void readsNoonAndMidnightAsTwelve() {
        assertThat(KoreanClock.time(LocalTime.NOON)).isEqualTo("오후 12시");
        assertThat(KoreanClock.time(LocalTime.MIDNIGHT)).isEqualTo("오전 12시");
        assertThat(KoreanClock.time(LocalTime.of(0, 30))).isEqualTo("오전 12시 30분");
    }

    @Test
    void dropsTheSecondMeridiemOnlyWhenItIsTheSame() {
        assertThat(range("2026-10-16T15:00", "2026-10-16T17:00", false)).isEqualTo("오후 3시~5시");
        assertThat(range("2026-10-16T15:30", "2026-10-16T17:00", false)).isEqualTo("오후 3시 30분~5시");
        assertThat(range("2026-10-16T15:00", "2026-10-16T17:30", false)).isEqualTo("오후 3시~5시 30분");
        assertThat(range("2026-10-16T11:00", "2026-10-16T13:00", false)).isEqualTo("오전 11시~오후 1시");
        assertThat(range("2026-10-16T11:00", "2026-10-16T12:00", false)).isEqualTo("오전 11시~오후 12시");
    }

    @Test
    void namesTheDaysWhenAskedOrWhenTheEndIsAnotherDay() {
        assertThat(range("2026-10-16T15:00", "2026-10-16T17:00", true)).isEqualTo("10월 16일 오후 3시~5시");
        assertThat(range("2026-10-16T15:00", "2026-10-17T11:00", true)).isEqualTo("10월 16일 오후 3시~10월 17일 오전 11시");
        assertThat(range("2026-10-16T22:00", "2026-10-17T00:00", true)).isEqualTo("10월 16일 오후 10시~10월 17일 오전 12시");
    }

    /** 반복 계열은 날을 붙이지 않는다 — 밤을 넘기면 오전/오후를 둘 다 쓴다. */
    @Test
    void leavesTheDaysOutForASeries() {
        assertThat(KoreanClock.range(at("2026-10-16T23:00"), at("2026-10-17T01:00"), false, false))
                .isEqualTo("오후 11시~오전 1시");
        assertThat(KoreanClock.range(at("2026-10-16T13:00"), at("2026-10-17T14:00"), false, false))
                .isEqualTo("오후 1시~오후 2시");
    }

    @Test
    void writesTheStartAloneWithoutALaterEnd() {
        assertThat(KoreanClock.range(at("2026-10-16T15:00"), null, false, true)).isEqualTo("오후 3시");
        assertThat(KoreanClock.range(at("2026-10-16T15:00"), at("2026-10-16T15:00"), true, true))
                .isEqualTo("10월 16일 오후 3시");
    }

    @Test
    void writesADeadlineWithTheDay() {
        assertThat(KoreanClock.dateTime(at("2026-10-20T18:00"))).isEqualTo("10월 20일 오후 6시");
    }

    private static String range(String start, String end, boolean withDate) {
        return KoreanClock.range(at(start), at(end), withDate, true);
    }

    private static ZonedDateTime at(String local) {
        return ZonedDateTime.parse(local + ":00+09:00[Asia/Seoul]");
    }
}
