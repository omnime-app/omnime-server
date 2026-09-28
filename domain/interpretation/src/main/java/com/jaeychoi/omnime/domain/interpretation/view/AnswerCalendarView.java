package com.jaeychoi.omnime.domain.interpretation.view;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 달력에 물은 말({@link ViewConditions})에 답한다 — <b>일정을 찾는 것은 서버다.</b> AI는 조건만 만들었다. 찾는 길은 앱의 달력 목록과
 * 같다({@link CalendarViewLookup}): 내 일정과 함께하는 일정, 반복은 회차로 펼쳐, 회차 시작 순.
 *
 * <ul>
 *   <li>기간은 사용자 시간대의 날짜로 반열린 {@code [from, to)}다. 기간을 말하지 않았으면 오늘 하루, 끝을 말하지 않았거나 끝이 시작보다
 *       앞이면 시작한 날 하루다.
 *   <li>기간은 {@value #MAX_RANGE_DAYS}일까지다 — 넘으면 끝을 당긴다. "올해 남은 일정"이 몇 년치 회차를 펼치게 두지 않는다.
 *   <li>"다음 ~ 언제야"({@code next})는 지금부터 {@value #MAX_RANGE_DAYS}일 안에서 처음 맞는 회차 하나다. 지금 진행 중인 회차도
 *       든다 — 달력의 기간 조회와 같은 겹침 규칙이다. 다만 이미 해낸 회차(체크한 할 일·챌린지)는 건너뛴다
 *       ({@link ViewConditions#matchesNext}). 맞은 수는 1이나 0이다.
 *   <li>성격·이름·해냈는지로 거른 뒤 앞의 {@value #SHOWN}줄만 남기고 맞은 수는 전부 센다.
 * </ul>
 *
 * <p><b>하나도 맞지 않아도 답이다.</b> "10월 6일은 비어 있어요"는 찾지 못한 것이 아니라 찾아 본 결과다 — 맞은 수 0인 답을 돌려준다.
 */
@RequiredArgsConstructor
public class AnswerCalendarView {

    /** 답에 싣는 줄 수. 나머지는 앱이 같은 기간의 달력 목록으로 연다. */
    public static final int SHOWN = 5;

    /** 한 번에 찾는 기간의 상한(일). */
    public static final int MAX_RANGE_DAYS = 366;

    private final CalendarViewLookup calendar;

    /** @param now 사용자 시간대의 지금. 해석의 지시문과 같은 "지금"이어야 모델이 푼 "오늘"과 서버의 오늘이 같다 */
    public CalendarViewAnswer answer(UUID userId, ViewConditions asked, ZonedDateTime now) {
        ZoneId zone = now.getZone();
        LocalDate today = now.toLocalDate();
        if (asked.next()) {
            LocalDate until = today.plusDays(MAX_RANGE_DAYS);
            List<ViewItem> first = calendar.within(userId, now.toOffsetDateTime(), startOf(until, zone)).stream()
                    .filter(asked::matchesNext)
                    .limit(1)
                    .map(CalendarEntry::item)
                    .toList();
            return new CalendarViewAnswer(asked.within(today, until), first.size(), first);
        }
        LocalDate from = asked.from() != null ? asked.from() : today;
        LocalDate to = asked.to() != null && asked.to().isAfter(from) ? asked.to() : from.plusDays(1);
        if (to.isAfter(from.plusDays(MAX_RANGE_DAYS))) {
            to = from.plusDays(MAX_RANGE_DAYS);
        }
        List<ViewItem> matched = calendar.within(userId, startOf(from, zone), startOf(to, zone)).stream()
                .filter(asked::matches)
                .map(CalendarEntry::item)
                .toList();
        return new CalendarViewAnswer(
                asked.within(from, to), matched.size(), matched.subList(0, Math.min(SHOWN, matched.size())));
    }

    private static OffsetDateTime startOf(LocalDate day, ZoneId zone) {
        return day.atStartOfDay(zone).toOffsetDateTime();
    }
}
