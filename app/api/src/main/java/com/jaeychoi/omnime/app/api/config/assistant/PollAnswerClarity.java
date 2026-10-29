package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.HashSet;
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
 *
 * <p>위의 셋은 이번 턴의 말만 본다. 그런데 답은 앞 턴의 말("토요일 돼" → "응 보내 줘")로도 지어진다. 그래서 <b>모델이 고른 칸</b>도
 * 후보와 견준다({@link #slotsUnclear}) — 이번 턴의 말이 받쳐 주지 않으면 흐릿하다.
 *
 * <ul>
 *   <li><b>같은 요일의 후보 중 일부만 골랐다</b> — 고른 날의 날짜(숫자·범위)나 주를 이번 턴에 말하지 않았다. "다 돼"처럼 그 요일을
 *       모두 골랐으면 고를 것이 없었다
 *   <li><b>시간대 조율에 때를 좁혔는데 이번 턴에 몇 시인지 말하지 않았다</b> — 하루 창 전체가 아닌 때를 앞 턴의 말이나 짐작으로 지었다
 *   <li><b>말한 때가 창 밖으로 걸쳐 잘렸다</b> — "8시부터"인데 창이 9시부터다. 남은 칸만 보내면 말한 것과 다르다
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

    /** 주를 못 박는 말 — 그 주의 요일이면 날이 하나다. */
    private static final Pattern PINNED_WEEK = Pattern.compile("이번\\s*주|다음\\s*주|다다음\\s*주|담주|[첫둘셋넷]째\\s*주");
    /** 날짜 범위 — "27~29일", "27-29", "27일부터 29일". */
    private static final Pattern DAY_RANGE =
            Pattern.compile("(?<![0-9])([0-9]{1,2})\\s*일?\\s*(?:~|-|–|부터)\\s*([0-9]{1,2})(?![0-9])");
    /** 숫자 하나 — 시각("3시", "14:00", "30분")은 빼고. */
    private static final Pattern NUMBER = Pattern.compile("(?<![0-9:])([0-9]{1,2})(?![0-9:]|\\s*[시분])");

    /**
     * 모델이 고른 칸이 이번 턴의 말로 받쳐지지 않는가.
     *
     * @param said 이번 턴의 사람의 말
     * @param chunks 모델이 옮긴 때({@code my_times}) — 이미 모양을 본 것
     * @param windowStart 시간대 조율의 하루 창 시작(하루 종일 조율이면 비어 있다)
     * @param windowEnd 하루 창 끝
     */
    static boolean slotsUnclear(
            String said,
            List<String> chunks,
            List<LocalDate> candidates,
            TimePollUnit unit,
            LocalTime windowStart,
            LocalTime windowEnd) {
        Set<LocalDate> allowed = Set.copyOf(candidates);
        Set<LocalDate> chosen = new HashSet<>();
        for (String chunk : chunks) {
            LocalDate day = LocalDate.parse(chunk.substring(0, 10));
            if (!allowed.contains(day)) {
                continue;
            }
            chosen.add(day);
            if (unit == TimePollUnit.TIME) {
                Span span = spanOf(chunk);
                if (narrowed(span, windowStart, windowEnd)) {
                    return true;
                }
                if (!wholeWindow(span, windowStart, windowEnd)
                        && !CLOCK.matcher(said).find()) {
                    return true;
                }
            }
        }
        return pickedSomeOfAWeekday(said, chosen, candidates);
    }

    /** 고른 날 중 같은 요일의 다른 후보를 두고 고른 날이 있는데, 이번 턴의 말이 그 날을 못 박지 않았다. */
    static boolean pickedSomeOfAWeekday(String said, Set<LocalDate> chosen, List<LocalDate> candidates) {
        if (PINNED_WEEK.matcher(said).find()) {
            return false;
        }
        Set<Integer> named = namedDays(said);
        for (LocalDate day : chosen) {
            List<LocalDate> sameWeekday = candidates.stream()
                    .filter(candidate -> candidate.getDayOfWeek() == day.getDayOfWeek())
                    .toList();
            if (sameWeekday.size() > 1 && !chosen.containsAll(sameWeekday) && !named.contains(day.getDayOfMonth())) {
                return true;
            }
        }
        return false;
    }

    /** 이번 턴에 말한 날짜의 일(日) — 숫자 하나와 범위 안의 날. */
    private static Set<Integer> namedDays(String said) {
        Set<Integer> days = new HashSet<>();
        Matcher range = DAY_RANGE.matcher(said);
        while (range.find()) {
            int from = Integer.parseInt(range.group(1));
            int to = Integer.parseInt(range.group(2));
            for (int day = Math.min(from, to); day <= Math.max(from, to); day++) {
                days.add(day);
            }
        }
        Matcher number = NUMBER.matcher(said);
        while (number.find()) {
            days.add(Integer.parseInt(number.group(1)));
        }
        return days;
    }

    /** 말한 때 하나 — 끝이 자정이면 다음 날 0시. */
    private record Span(LocalDateTime from, LocalDateTime to) {}

    private static Span spanOf(String chunk) {
        String[] parts = chunk.split("/");
        LocalDateTime from = LocalDateTime.parse(parts[0]);
        LocalTime to = LocalTime.parse(parts[1]);
        return new Span(from, endOf(from.toLocalDate(), to));
    }

    private static LocalDateTime endOf(LocalDate day, LocalTime at) {
        return at.equals(LocalTime.MIDNIGHT) ? day.plusDays(1).atStartOfDay() : day.atTime(at);
    }

    /** 창 밖으로 걸치거나 칸 경계에 맞지 않아 칸으로 옮길 때 잘린다. */
    private static boolean narrowed(Span span, LocalTime windowStart, LocalTime windowEnd) {
        LocalDate day = span.from().toLocalDate();
        boolean outside =
                span.from().isBefore(day.atTime(windowStart)) || span.to().isAfter(endOf(day, windowEnd));
        return outside || !aligned(span.from()) || !aligned(span.to());
    }

    private static boolean wholeWindow(Span span, LocalTime windowStart, LocalTime windowEnd) {
        LocalDate day = span.from().toLocalDate();
        return span.from().equals(day.atTime(windowStart)) && span.to().equals(endOf(day, windowEnd));
    }

    private static boolean aligned(LocalDateTime at) {
        return at.getMinute() % ProposeTimePollTool.SLOT_MINUTES == 0 && at.getSecond() == 0 && at.getNano() == 0;
    }
}
