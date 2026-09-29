package com.jaeychoi.omnime.domain.interpretation.view;

import java.util.List;

/**
 * 달력에 물은 말의 답 — 찾은 조건과 맞은 수, 앞의 몇 줄. 요청 하나에 하나만 남는다.
 *
 * <p><b>줄의 차례가 곧 번호다</b>(1부터). 사용자가 "2번 4시로"라고 하면 이 차례로 찾는다. 줄의 일정이 나중에 지워지면 그 줄만
 * 그리지 않고 나머지 번호는 그대로 둔다 — 사용자가 본 번호가 바뀌면 "2번"이 다른 일정을 가리킨다.
 *
 * @param conditions 서버가 실제로 찾은 조건. 기간은 언제나 차 있다
 * @param total 맞은 회차 전부의 수. 줄보다 많으면 앱이 "N개 더 보기"로 같은 기간의 달력 목록을 연다
 * @param items 앞에서부터 {@link AnswerCalendarView#SHOWN}줄까지
 */
public record CalendarViewAnswer(ViewConditions conditions, int total, List<ViewItem> items) {

    public CalendarViewAnswer {
        items = List.copyOf(items);
        if (conditions == null || conditions.from() == null || conditions.to() == null) {
            throw new IllegalArgumentException("an answer keeps the range it searched");
        }
        if (total < items.size()) {
            throw new IllegalArgumentException("total cannot be smaller than the shown items");
        }
    }
}
