package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 분석 지시문의 {@code ITEM} 줄에 실을 일정 하나. 메모는 여기 없다 — 요청할 때 읽어 잡에 남긴 것을 쓴다.
 *
 * @param kind 종류의 성격({@code PLAIN}·{@code TODO}·…). 무카테고리면 {@code PLAIN}이다
 * @param recurrence 반복 주기({@code WEEKLY} 같은 것). 반복하지 않으면 비어 있다
 * @param steps 지금 있는 하위 작업의 제목. 모델이 같은 줄을 다시 내밀지 않게 보여 준다
 * @param stepRoom 더 담을 수 있는 하위 작업 수(소유자 요금제 한도 - 지금 수). 0 아래면 0이다. 하위 작업을 가린 사람에게는 0이다
 * @param kindEditable 부른 사람이 종류를 바꿀 수 있는가. 종류는 소유자만 바꾼다 — 함께 편집하는 사람의 분석은 종류 고치기를 내밀지 않는다
 * @param locationEditable 부른 사람이 장소를 바꿀 수 있는가. 장소를 가린 사람은 바꾸지도 못한다
 * @param stops 여정의 코스 곳 이름, 차례대로. 여정이 아니면 비어 있다({@code null}) — 모델이 있는 곳을 다시 내밀지 않게 보여 준다
 */
public record AnalyzedSchedule(
        String title,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        boolean allDay,
        String kind,
        String recurrence,
        String location,
        List<String> steps,
        int stepRoom,
        boolean kindEditable,
        boolean locationEditable,
        List<String> stops) {

    public AnalyzedSchedule {
        steps = steps == null ? List.of() : List.copyOf(steps);
        stepRoom = Math.max(0, stepRoom);
        stops = stops == null ? null : List.copyOf(stops);
    }

    /** 여정이 아닌 일정 — 코스가 없다. */
    public AnalyzedSchedule(
            String title,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            String kind,
            String recurrence,
            String location,
            List<String> steps,
            int stepRoom,
            boolean kindEditable,
            boolean locationEditable) {
        this(
                title,
                startAt,
                endAt,
                allDay,
                kind,
                recurrence,
                location,
                steps,
                stepRoom,
                kindEditable,
                locationEditable,
                null);
    }
}
