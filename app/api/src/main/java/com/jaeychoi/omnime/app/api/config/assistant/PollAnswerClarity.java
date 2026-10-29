package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollUnit;

/**
 * 사람의 말을 일정 조율의 후보 칸으로 옮긴 것이 흐릿한가 — 그러면 자동 모드여도 답을 바로 보내지 않고 카드로 묻는다(기획 2026-10-29 3절).
 * 모델의 확신과 상관없이 코드가 가른다. 흐릿한 것은 셋이다.
 *
 * <ul>
 *   <li><b>요일이 후보 둘 이상에 걸린다</b> — "토요일 돼"인데 후보에 토요일이 둘이다. 날짜("7일", "11/7")나 주("이번 주", "다음 주")를
 *       함께 말했으면 걸리지 않는다
 *   <li><b>때의 경계가 없다</b> — 시간대 조율에 "오후", "저녁"처럼 말하고 몇 시인지는 말하지 않았다. 모델이 경계를 지어낸 것이다
 *   <li><b>말한 때 중 후보에 들지 않는 것이 있다</b> — 모델이 옮긴 때의 일부가 칸이 되지 못했다. 남은 칸만 보내면 말한 것과 다르다
 * </ul>
 */
final class PollAnswerClarity {

    private static final Map<String, Set<DayOfWeek>> WEEKDAY_WORDS = Map.of(
            "월", EnumSet.of(DayOfWeek.MONDAY),
            "화", EnumSet.of(DayOfWeek.TUESDAY),
            "수", EnumSet.of(DayOfWeek.WEDNESDAY),
            "목", EnumSet.of(DayOfWeek.THURSDAY),
            "금", EnumSet.of(DayOfWeek.FRIDAY),
            "토", EnumSet.of(DayOfWeek.SATURDAY),
            "일", EnumSet.of(DayOfWeek.SUNDAY));
    /** "토요일", "토욜". 앞이 숫자면 날짜("10일요일"은 없다)라 보지 않는다. */
    private static final Pattern WEEKDAY = Pattern.compile("(?<![0-9])([월화수목금토일])(?:요일|욜)");

    private static final Pattern WEEKEND = Pattern.compile("주말");
    /** 날을 못 박는 말 — "7일", "11/7", "11월", "이번 주", "다음 주", "담주", "다다음 주", "첫째 주". */
    private static final Pattern PINNED_DAY = Pattern.compile(
            "[0-9]{1,2}\\s*일(?!요)|[0-9]{1,2}\\s*/\\s*[0-9]{1,2}|[0-9]{1,2}\\s*월|이번\\s*주|다음\\s*주|다다음\\s*주|담주|[첫둘셋넷]째\\s*주");

    /** 때를 뭉뚱그린 말. */
    private static final Pattern PART_OF_DAY = Pattern.compile("오전|오후|아침|점심|저녁|밤|낮|새벽");
    /** 몇 시인지 — "3시", "15:00", "정오", "자정". */
    private static final Pattern CLOCK = Pattern.compile("[0-9]{1,2}\\s*시|[0-9]{1,2}:[0-9]{2}|정오|자정");

    private PollAnswerClarity() {}

    /**
     * @param said 이번 턴의 사람의 말
     * @param candidates 조율의 후보 날짜
     * @param unit 하루 종일 조율인지 시간대 조율인지
     * @param droppedChunks 모델이 옮긴 때 중 칸이 되지 못한 것의 수
     */
    static boolean unclear(String said, List<LocalDate> candidates, TimePollUnit unit, int droppedChunks) {
        if (droppedChunks > 0) {
            return true;
        }
        return weekdayHitsSeveral(said, candidates) || (unit == TimePollUnit.TIME && timeWithoutBoundary(said));
    }

    static boolean weekdayHitsSeveral(String said, List<LocalDate> candidates) {
        if (PINNED_DAY.matcher(said).find()) {
            return false;
        }
        Set<DayOfWeek> named = EnumSet.noneOf(DayOfWeek.class);
        Matcher weekday = WEEKDAY.matcher(said);
        while (weekday.find()) {
            named.addAll(WEEKDAY_WORDS.get(weekday.group(1)));
        }
        boolean weekend = WEEKEND.matcher(said).find();
        if (weekend) {
            named.addAll(EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY));
        }
        if (weekend
                && candidates.stream()
                                .filter(day -> day.getDayOfWeek() == DayOfWeek.SATURDAY
                                        || day.getDayOfWeek() == DayOfWeek.SUNDAY)
                                .map(day -> day.minusDays(day.getDayOfWeek().getValue() - 6L))
                                .distinct()
                                .count()
                        > 1) {
            // 주말이 둘 이상이다.
            return true;
        }
        for (DayOfWeek day : named) {
            if (candidates.stream()
                            .filter(candidate -> candidate.getDayOfWeek() == day)
                            .count()
                    > 1) {
                return true;
            }
        }
        return false;
    }

    static boolean timeWithoutBoundary(String said) {
        return PART_OF_DAY.matcher(said).find() && !CLOCK.matcher(said).find();
    }
}
