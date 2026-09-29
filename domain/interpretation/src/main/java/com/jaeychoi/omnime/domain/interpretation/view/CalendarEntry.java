package com.jaeychoi.omnime.domain.interpretation.view;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 달력의 한 줄 — 회차 하나를 <b>보는 사람의 모습으로</b>. 앱의 달력이 그리는 것과 같다: 함께하는 일정도 들고, 반복 계열은 회차마다
 * 한 줄이며, 옮긴 회차는 옮긴 시각이고, 이 회차만 바꾼 이름이 있으면 그 이름이다.
 *
 * @param occurrenceDate 회차가 여럿인 일정이면 이 회차의 원래 날짜. 회차가 하나뿐이면 비어 있다({@link ViewItem})
 * @param kind 보는 사람이 보는 종류의 성격 — 내 일정은 내 종류, 함께하는 일정은 소유자 종류. 종류가 없으면 비어 있다
 * @param recurring 반복 계열인가
 * @param completed 이 회차에 완료 기록이 있는가 — 달력의 체크와 같은 기록이다. 체크가 붙지 않는 성격이면 뜻이 없다
 */
public record CalendarEntry(
        UUID scheduleId,
        LocalDate occurrenceDate,
        String title,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        boolean allDay,
        ViewKind kind,
        boolean recurring,
        boolean completed) {

    /** 답에 남길 모양. */
    public ViewItem item() {
        return new ViewItem(scheduleId, occurrenceDate);
    }

    /** 해냈는지가 뜻이 있는 줄인가 — 체크가 붙는 성격(할 일·챌린지)이다. */
    public boolean checkable() {
        return kind != null && kind.checkable();
    }
}
