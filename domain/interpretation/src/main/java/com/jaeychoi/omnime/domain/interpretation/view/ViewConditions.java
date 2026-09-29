package com.jaeychoi.omnime.domain.interpretation.view;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * 달력에 물은 말을 옮긴 <b>찾기 조건</b>. AI는 이것만 만든다 — 일정을 찾는 것은 서버이고, 답의 문장("10월 6일(월) 일정은 3개예요")은
 * 앱이 찾은 값으로 쓴다.
 *
 * <p>모델이 적은 그대로일 때는 기간이 비어 있을 수 있다({@link AnswerCalendarView}가 오늘 하루로 채운다). 답에 남는 조건은 서버가
 * 실제로 찾은 기간으로 채워져 있다 — 앱의 "N개 더 보기"가 AI를 다시 부르지 않고 같은 기간의 달력 목록을 연다.
 *
 * @param from 사용자 시간대의 날짜, 이날부터(포함)
 * @param to 이날 전까지(반열린 구간 {@code [from, to)}). 하루면 다음 날이다
 * @param kinds 거를 성격. 비어 있으면 전부이고 종류 없는 일정도 든다
 * @param query 제목에 든 말("치과"). 대소문자를 가리지 않는 부분 일치다. 물은 말이 이름을 대지 않았으면 비어 있다
 * @param status 해냈는지로 거르는 말. 없으면 가리지 않는다
 * @param next "다음 ~ 언제야" — 지금부터 처음 맞는 회차 하나
 */
public record ViewConditions(
        LocalDate from, LocalDate to, List<ViewKind> kinds, String query, ViewStatus status, boolean next) {

    public ViewConditions {
        kinds = kinds == null ? List.of() : kinds.stream().distinct().toList();
        query = query == null || query.isBlank() ? null : query.strip();
    }

    /** 서버가 실제로 찾은 기간을 적은 조건. */
    public ViewConditions within(LocalDate searchedFrom, LocalDate searchedTo) {
        return new ViewConditions(searchedFrom, searchedTo, kinds, query, status, next);
    }

    /** 이 조건에 맞는 줄인가. 기간은 찾을 때 이미 걸렀으므로 여기서는 성격·이름·해냈는지만 본다. */
    public boolean matches(CalendarEntry entry) {
        if (!kinds.isEmpty() && (entry.kind() == null || !kinds.contains(entry.kind()))) {
            return false;
        }
        if (query != null
                && (entry.title() == null
                        || !entry.title().toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))) {
            return false;
        }
        if (status == null) {
            return true;
        }
        return entry.checkable() && entry.completed() == (status == ViewStatus.DONE);
    }

    /**
     * "다음 ~ 언제야"의 답이 될 수 있는가 — 맞으면서, <b>이미 해낸 회차가 아니다</b>(2026-09-29 결정). 매일 하는 챌린지를 오늘 체크했으면
     * "다음 챌린지"는 오늘이 아니라 내일 회차다. 체크가 없는 성격(기념일·보통 일정)은 {@link #matches} 그대로다.
     */
    public boolean matchesNext(CalendarEntry entry) {
        return matches(entry) && !(entry.checkable() && entry.completed());
    }
}
