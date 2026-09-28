package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * AI가 읽어낸 여정의 코스 한 곳. 확정 쪽의 {@code CourseStop}과 모양이 같지만 별도 타입이다 — {@code domain:interpretation}은
 * {@code domain:schedule}을 알지 못하고, 둘 사이의 변환은 {@code app:api}가 한다({@link DraftRecurrence}와 같은 선).
 *
 * <p>{@code day}는 <b>입력이 말한 날</b>이다. 모델이 날을 대지 않은 줄은 제안을 만들 때 여정의 첫 날로 둔다
 * ({@link DraftCourse#placedOn}) — 카드에 보일 때 이미 어느 날인지 정해져 있어야 앱이 날마다 묶어 그린다. 여정 기간 밖의 날도
 * 버리지 않는다 — 앱이 "기간 밖 코스"로 따로 보여 주고, 사용자가 옮기거나 지운다.
 *
 * <p>{@code time}은 벽시계 시각이고 없으면 그날의 "시간 미정"이다. 빈 장소는 없는 것이다.
 */
public record DraftCourseStop(LocalDate day, LocalTime time, String title, String location) {

    public DraftCourseStop {
        title = title == null ? null : title.strip();
        location = location == null || location.isBlank() ? null : location.strip();
    }

    /** 날을 정한 사본. 이미 날이 있으면 그대로다. */
    DraftCourseStop on(LocalDate firstDay) {
        return day != null ? this : new DraftCourseStop(firstDay, null, title, location);
    }
}
