package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;

/**
 * AI 응답 JSON의 바깥 모양. 시간표 사진 한 장이나 공지 한 줄에 일정이 여럿 들어 있을 수 있어 결과는
 * 배열이다.
 *
 * <p>{@code truncated}는 <b>모델이 상한에 걸려 다 담지 못했다</b>는 신호다. 상한을 넘겨 온 응답을
 * 서버가 잘라도 같은 값이 선다. 이 신호가 없으면 초과분은 조용히 사라지고, 그건 한 건만 뽑던 시절의
 * 버그를 상한만 옮겨 그대로 되풀이하는 것이다.
 */
record InterpretedSchedules(List<InterpretedSchedule> events, boolean truncated) {

    InterpretedSchedules {
        events = events == null ? List.of() : List.copyOf(events);
    }
}
