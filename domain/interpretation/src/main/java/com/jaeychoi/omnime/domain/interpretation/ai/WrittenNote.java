package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * 해석에 함께 보낸 메모 한 장 — 글과 <b>쓴 시각</b>. 메모장 모듈의 메모가 아니라 그 사본이다. 보내는 순간 메모장에서 빠져
 * 이 잡이 들고 있고, 해석은 메모장 모듈을 알지 못한다.
 *
 * <p>{@code writtenAt}이 따로 있는 까닭은 메모 안의 상대 날짜다. 9월 20일에 적은 "내일"은 보낸 날이 아니라 <b>적은 날</b>의
 * 다음 날이다. 그래서 읽을 때 메모마다 제 기준 시각을 준다.
 */
public record WrittenNote(String text, Instant writtenAt) {

    /** 적은 차례 — 오래된 것이 먼저다. 대화를 읽듯 시간 순서로 읽힌다. */
    public static final Comparator<WrittenNote> OLDEST_FIRST = Comparator.comparing(WrittenNote::writtenAt);

    /** 비어 있으면 빈 목록, 있으면 적은 차례로 정렬한 사본. */
    public static List<WrittenNote> inWrittenOrder(List<WrittenNote> notes) {
        return notes == null ? List.of() : notes.stream().sorted(OLDEST_FIRST).toList();
    }
}
