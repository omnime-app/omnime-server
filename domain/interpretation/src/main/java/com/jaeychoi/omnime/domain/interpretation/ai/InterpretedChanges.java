package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

/**
 * 변경이 <b>바꾸려는 값</b>. 바뀐 뒤의 사실만 담는다.
 *
 * <p><b>빈 칸은 "모른다"가 아니라 "안 바뀐다"는 뜻이다.</b> 모델은 사용자의 달력을 보지 못하므로 기존
 * 값을 알 길이 없고, 알 필요도 없다 — 그 값을 아는 것은 대상 일정 자신이다. 그래서 여기 없는 필드는
 * 반영할 때 그대로 남는다.
 *
 * <p><b>시간을 바꾸는 축이 넷인 이유는 사용자가 아는 것이 네 가지이기 때문이다.</b> 하나로 뭉치면
 * 그중 셋이 죽는다.
 *
 * <ul>
 *   <li>{@code startAt} — 날짜와 시각을 둘 다 말했다("내일 3시로")
 *   <li>{@code date} — 날짜만 말했다("9월 13일로"). 시각은 대상의 것을 지킨다
 *   <li>{@code dateShiftDays} — 날짜를 상대로 말했다("10일 뒤로", "하루 당겨"는 −1).
 *       <b>대상마다 제 날짜에 더하므로 여러 건을 함께 옮길 때 유일하게 맞는 칸이다</b> —
 *       {@code date}는 전부를 같은 날짜로 몰아 버린다
 *   <li>{@code timeOfDay} — 시각만 말했다("3시로"). 날짜는 대상의 것을 지킨다.
 *       이 칸이 없으면 "발표 준비 3시로 옮겨줘"가 통째로 버려진다 — 대상의 날짜를 모르니
 *       {@code startAt}을 만들 수 없기 때문이다
 * </ul>
 *
 * <p>배타 관계는 둘이다. {@code startAt}은 가장 구체적이라 나머지 셋을 이기고,
 * {@code date}와 {@code dateShiftDays}는 서로를 밀어낸다. {@code timeOfDay}는 날짜 칸과 <b>함께 올 수
 * 있다</b> — "내일로 옮기고 3시로"가 한 마디다.
 *
 * <p><b>제목과 설명은 여기 없다.</b> 열 수는 있지만 지금은 열지 않는다 — {@code ScheduleDraft}의
 * {@code title}이 변경·취소에서 "대상을 가리키는 이름"이라, 새 제목을 같은 칸에 담으면 방금 갈라 놓은
 * 두 축이 한 칸에서 다시 만난다.
 */
public record InterpretedChanges(
        OffsetDateTime startAt,
        LocalDate date,
        Integer dateShiftDays,
        LocalTime timeOfDay,
        OffsetDateTime endAt,
        String location,
        Boolean allDay) {

    /** 바꿀 것이 하나라도 있는지. 아무것도 안 바뀌는 변경은 제안이 될 수 없다. */
    public boolean changesAnything() {
        return startAt != null
                || date != null
                || dateShiftDays != null
                || timeOfDay != null
                || endAt != null
                || (location != null && !location.isBlank())
                || allDay != null;
    }
}
