package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarCalendarKind;
import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * 사람이 말한 음력 날 — 모델은 말한 그대로 적고 양력 날은 서버가 음력 달 자료로 찾는다(실측 10-31: 모델이 스스로 양력으로 바꿔 날이 틀렸다). 날짜
 * 짝은 자료 파일({@code lunar/korean.json})에서 읽은 것이다: 2026년 음력 9월은 10월 11일부터 29일, 2027년 음력 9월 20일은 10월 19일, 2025년에만
 * 윤6월이 있고(7월 25일부터), 2028년 윤5월은 6월 23일부터다.
 */
class LunarDayTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 2);

    private static LunarDay.Written written(String value) {
        return LunarDay.written(value, "start").orElseThrow();
    }

    private static ScheduleLunar korean(int month, int day, boolean leap) {
        return new ScheduleLunar(LunarCalendarKind.KOREAN, month, day, leap);
    }

    @Test
    void readsTheLunarDateAsSaidInAField() {
        assertThat(written("음력 9월 20일").day()).isEqualTo(new LunarDay(9, 20, false));
        assertThat(written("음력 윤6월 20일").day()).isEqualTo(new LunarDay(6, 20, true));
        assertThat(written("음력 9.20").day()).isEqualTo(new LunarDay(9, 20, false));
        assertThat(written("음력 9/20").day()).isEqualTo(new LunarDay(9, 20, false));
        assertThat(written("음력 1일").day()).isEqualTo(new LunarDay(null, 1, false));
        assertThat(written("음력 9월 20일").allDay()).isTrue();
        assertThat(written("음력 9월 20일 19:00").time()).contains(LocalTime.of(19, 0));
        assertThat(written("음력 9월 20일T07:30").time()).contains(LocalTime.of(7, 30));
    }

    @Test
    void aSolarDateIsNotLunar() {
        assertThat(LunarDay.written("2026-11-04", "start")).isEmpty();
        assertThat(LunarDay.written("2026-11-04T19:00", "start")).isEmpty();
    }

    @Test
    void aBrokenLunarFieldIsRejectedNotGuessed() {
        assertThatThrownBy(() -> LunarDay.written("음력 13월 3일", "start")).isInstanceOf(ToolRejectedException.class);
        assertThatThrownBy(() -> LunarDay.written("음력 9월 31일", "start")).isInstanceOf(ToolRejectedException.class);
        assertThatThrownBy(() -> LunarDay.written("음력 9월 20일 25:00", "start"))
                .isInstanceOf(ToolRejectedException.class);
        assertThatThrownBy(() -> LunarDay.written("음력 9월 20일쯤", "start")).isInstanceOf(ToolRejectedException.class);
        // "음"만으로 줄인 꼴은 음력으로 읽지 않는다 — 양력 날 칸으로 가서 모양이 틀렸다고 거절된다.
        assertThat(LunarDay.written("음 9.20", "start")).isEmpty();
    }

    @Test
    void theNextDateIsFoundInTheLunarTableNotCopiedAsSolar() {
        // 올해 음력 9월 20일(10월 30일)은 지났다 — 내년 음력 9월 20일. 같은 숫자의 양력 날(9월 20일)이 아니다.
        assertThat(written("음력 9월 20일").startFrom(TODAY, "start"))
                .isEqualTo(new LunarDay.Start(LocalDate.of(2027, 10, 19), korean(9, 20, false)));
        assertThat(written("음력 10월 1일").startFrom(TODAY, "start").date()).isEqualTo(LocalDate.of(2026, 11, 9));
        // 오늘이 그 날이면 오늘이다.
        assertThat(written("음력 9월 23일").startFrom(TODAY, "start").date()).isEqualTo(TODAY);
    }

    @Test
    void aMissingThirtiethFallsOnTheTwentyNinth() {
        LunarDay.Start start = written("음력 9월 30일").startFrom(TODAY, "start");

        // 올해 음력 9월은 29일까지 — 11월 8일(음력 9월 29일).
        assertThat(start.date()).isEqualTo(LocalDate.of(2026, 11, 8));
        // 매년이면 30일을 지키고(엔진이 해마다 옮긴다), 한 번뿐이면 그 날 정확히다.
        assertThat(start.lunar().fittedTo(start.date(), ScheduleRecurrence.YEARLY))
                .isEqualTo(korean(9, 30, false));
        assertThat(start.lunar().fittedTo(start.date(), ScheduleRecurrence.NONE))
                .isEqualTo(korean(9, 29, false));
    }

    @Test
    void aLeapMonthInAYearWithoutItIsTheNormalMonth() {
        LunarDay.Start start = written("음력 윤6월 20일").startFrom(TODAY, "start");

        // 2026·2027년에는 윤6월이 없다 — 2027년 음력 6월 20일(7월 23일).
        assertThat(start.date()).isEqualTo(LocalDate.of(2027, 7, 23));
        assertThat(start.lunar().fittedTo(start.date(), ScheduleRecurrence.YEARLY))
                .isEqualTo(korean(6, 20, true));
        assertThat(start.lunar().fittedTo(start.date(), ScheduleRecurrence.NONE))
                .isEqualTo(korean(6, 20, false));
    }

    @Test
    void aLeapMonthInAYearWithItIsTheLeapMonth() {
        LunarDay.Start start = written("음력 윤5월 10일").startFrom(LocalDate.of(2028, 1, 1), "start");

        assertThat(start.date()).isEqualTo(LocalDate.of(2028, 7, 2));
        assertThat(start.lunar().fittedTo(start.date(), ScheduleRecurrence.NONE))
                .isEqualTo(korean(5, 10, true));
    }

    @Test
    void aDayWithoutAMonthIsTheNextSuchDayOfAnyMonth() {
        LunarDay.Start start = written("음력 1일").startFrom(TODAY, "start");

        assertThat(start).isEqualTo(new LunarDay.Start(LocalDate.of(2026, 11, 9), korean(10, 1, false)));
        assertThat(start.lunar().fittedTo(start.date(), ScheduleRecurrence.MONTHLY))
                .isEqualTo(korean(10, 1, false));
    }

    @Test
    void outsideTheLunarDataNothingIsProposed() {
        // 자료는 음력 2049년까지 — 2049년 음력 12월 1일(12월 25일)이 지나면 다음 해가 없다.
        assertThatThrownBy(() -> written("음력 12월 1일").startFrom(LocalDate.of(2049, 12, 30), "start"))
                .isInstanceOf(ToolRejectedException.class)
                .satisfies(e -> assertThat(((ToolRejectedException) e).detail()).contains("propose nothing"));
    }

    @Test
    void theTimeIsKeptOnTheFoundDay() {
        LunarDay.Written timed = written("음력 9월 20일 19:00");
        LunarDay.Start start = timed.startFrom(TODAY, "start");

        assertThat(timed.at(start.date(), ZoneId.of("Asia/Seoul")).toLocalDateTime())
                .isEqualTo(LocalDate.of(2027, 10, 19).atTime(19, 0));
        assertThat(timed.allDay()).isFalse();
    }

    @Test
    void findsTheOnlyLunarDayInWhatWasSaid() {
        assertThat(LunarDay.in("음력8월15일 추석")).contains(new LunarDay(8, 15, false));
        assertThat(LunarDay.in("3월 3일 엄마 생신")).isEmpty();
        assertThat(LunarDay.in("음력 13월 3일")).isEmpty();
        assertThat(LunarDay.count("엄마 생신 음력 9월 20일, 아빠 생신 음력 3월 3일")).isEqualTo(2);
    }

    @Test
    void aBirthdayIsYearlyButAMealOnItIsNot() {
        assertThat(LunarDay.yearly("음력 3월 3일 엄마 생신")).isTrue();
        assertThat(LunarDay.yearly("음력 9월 9일 할아버지 제사")).isTrue();
        assertThat(LunarDay.yearly("음력 3월 3일 엄마 생신 식사")).isFalse();
        assertThat(LunarDay.yearly("음력 1월 1일 설날 여행")).isFalse();
        assertThat(LunarDay.monthly("매달 음력 1일 절에 가기")).isTrue();
    }

    /** 한 말에 음력 생신과 양력 생신이 같이 들면, 양력으로 적힌 기념일은 음력 날로 덮지 않는다(2026-11-02 점검). */
    @Test
    void aSolarAnniversarySaidBesideALunarOneStaysSolar() {
        String turn = "엄마 생신 음력 9월 20일, 아빠 생신 3월 5일 넣어 줘";

        assertThat(LunarDay.meantInTurn(turn, "2027-03-05", Optional.empty())).isEmpty();
        assertThat(LunarDay.meantInTurn(turn, "2027-03-05", Optional.of("아빠 생신")))
                .isEmpty();
    }

    /** 옛 지시문의 꼴 — 양력 칸에 적힌 달·날 그대로, 메모에 "음력". */
    @Test
    void theOldPromptsSolarFieldWithLunarNotesIsTheLunarDay() {
        assertThat(LunarDay.meantInTurn("엄마 생신 음력 9월 20일", "2026-09-20", Optional.of("음력 9월 20일")))
                .map(LunarDay.Written::day)
                .contains(new LunarDay(9, 20, false));
    }

    /** 모델이 스스로 셈한 날 — 그 양력 날이 바로 그 음력 날이면(2027년 음력 9월 20일은 10월 19일) 메모가 없어도 그 음력 날이다. */
    @Test
    void aDayTheModelConvertedItselfIsTheLunarDay() {
        assertThat(LunarDay.meantInTurn("엄마 생신 음력 9월 20일", "2027-10-19", Optional.empty()))
                .map(LunarDay.Written::day)
                .contains(new LunarDay(9, 20, false));
        assertThat(LunarDay.meantInTurn("엄마 생신 음력 9월 20일", "2027-10-20", Optional.empty()))
                .isEmpty();
    }

    @Test
    void aTimedFieldOrATurnWithTwoLunarDaysIsLeftAlone() {
        assertThat(LunarDay.meantInTurn("엄마 생신 음력 9월 20일", "2027-10-19T19:00", Optional.of("음력")))
                .isEmpty();
        assertThat(LunarDay.meantInTurn("엄마 음력 9월 20일, 아빠 음력 3월 3일", "2027-10-19", Optional.of("음력")))
                .isEmpty();
    }

    @Test
    void lunarWordsLeaveTheNotes() {
        assertThat(LunarDay.withoutLunarWords("음력 9월 20일")).isEmpty();
        assertThat(LunarDay.withoutLunarWords("음력 9월 20일 · 케이크 사 가기")).contains("케이크 사 가기");
    }
}
