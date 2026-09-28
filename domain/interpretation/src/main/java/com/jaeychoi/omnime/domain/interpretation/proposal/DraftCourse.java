package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.time.LocalDate;
import java.util.List;

/**
 * 새 여정 제안이 함께 말한 코스. 일정의 <b>모양</b>이라 초안에 둔다 — 하위 작업(이미 있는 일정에 얹을 것)이 제안에 있는 것과
 * 다르다. 여정({@link DraftCategoryKind#ITINERARY})이 아닌 초안에는 언제나 비어 있다.
 *
 * <p>{@code truncated}는 모델이 상한({@code interpretation.max-course-stops})보다 많은 곳을 말해 앞의 것만 남겼다는 뜻이다.
 * 제안 수의 {@code truncated}와 같은 이유로 둔다 — 넘친 곳이 아무 신호 없이 사라지면 사용자는 코스가 그것뿐인 줄 안다.
 */
public record DraftCourse(List<DraftCourseStop> stops, boolean truncated) {

    private static final DraftCourse NONE = new DraftCourse(List.of(), false);

    public DraftCourse {
        stops = stops == null
                ? List.of()
                : stops.stream()
                        .filter(stop -> stop != null
                                && stop.title() != null
                                && !stop.title().isBlank())
                        .toList();
    }

    public static DraftCourse none() {
        return NONE;
    }

    public boolean isEmpty() {
        return stops.isEmpty();
    }

    /**
     * 날을 대지 않은 줄을 {@code firstDay}(여정의 첫 날)에, 시각 없이 둔 사본. 입력이 "안목 카페 → 초당 순두부"처럼 날 없이
     * 말했으면 여정이 시작하는 날의 코스로 읽는 것이 가장 덜 틀린다. 날을 댄 줄은 그대로다.
     */
    public DraftCourse placedOn(LocalDate firstDay) {
        if (firstDay == null || stops.stream().allMatch(stop -> stop.day() != null)) {
            return this;
        }
        return new DraftCourse(stops.stream().map(stop -> stop.on(firstDay)).toList(), truncated);
    }
}
