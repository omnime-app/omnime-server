package com.jaeychoi.omnime.domain.interpretation.proposal.course;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 코스를 고칠 수 있는 여정 하나와 그 코스. {@code firstDay}~{@code lastDay}는 여정의 날(일정 시간대, 끝이 0시 정각이면 그 전날까지)이고,
 * 날을 대지 않고 더한 곳이 서는 첫 날을 여기서 읽는다. 시각은 고를 후보로 내밀 때 쓴다.
 */
public record ItineraryCourse(
        UUID scheduleId,
        String title,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        LocalDate firstDay,
        LocalDate lastDay,
        List<CourseStopLine> stops) {

    public ItineraryCourse {
        stops = stops == null ? List.of() : List.copyOf(stops);
    }
}
