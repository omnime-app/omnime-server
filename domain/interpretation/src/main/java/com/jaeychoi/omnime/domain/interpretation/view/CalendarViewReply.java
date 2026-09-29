package com.jaeychoi.omnime.domain.interpretation.view;

import java.util.List;

/**
 * 대화 화면에 그릴 보기의 답 — 남긴 조건과 맞은 수, 그리고 줄들의 <b>지금</b> 모습. 줄의 일정이 지워졌거나 이제 볼 수 없으면 그 줄만
 * 빠지고 남은 줄의 번호는 그대로다({@link NumberedEntry#number}).
 */
public record CalendarViewReply(ViewConditions conditions, int total, List<NumberedEntry> items) {

    public CalendarViewReply {
        items = List.copyOf(items);
    }
}
