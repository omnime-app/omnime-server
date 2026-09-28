package com.jaeychoi.omnime.domain.interpretation.view;

import java.time.LocalDate;
import java.util.UUID;

/**
 * 보기의 답에 든 한 줄 — 어느 일정의 어느 회차인지. <b>남기는 것은 이것뿐이다.</b> 제목·시각은 그릴 때 지금 값으로 읽는다 — 답을
 * 받은 뒤에 옮기거나 이름을 바꾼 일정이 옛 모습으로 보이면 달력과 대화가 어긋난다.
 *
 * @param occurrenceDate 회차가 여럿인 일정(반복 계열, 며칠째 기념일)이면 그 회차의 <b>원래 날짜</b>(보는 사람의 시간대). 옮긴
 *     회차도 원래 날짜로 남아, 그릴 때 옮긴 자리로 찾아간다. 회차가 하나뿐인 일정이면 비어 있다
 */
public record ViewItem(UUID scheduleId, LocalDate occurrenceDate) {

    public ViewItem {
        if (scheduleId == null) {
            throw new IllegalArgumentException("a view item needs a schedule");
        }
    }
}
