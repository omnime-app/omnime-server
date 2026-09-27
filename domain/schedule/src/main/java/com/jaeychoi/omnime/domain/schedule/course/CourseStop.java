package com.jaeychoi.omnime.domain.schedule.course;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * 여정의 코스 한 곳. <b>날과 시각이 이 줄의 뜻이다</b> — 하위 작업(날이 없다)과 가르는 까닭이라 자기 표에 산다.
 *
 * <p>시각은 <b>벽시계 시각</b>이고 시간대가 없다. 여행지에서 기기 시간대가 바뀌어도 "15:30 협재"는 15:30이다. 없으면 그날의
 * "시간 미정"에 선다.
 *
 * <p>차례는 저장하지 않는다. 날 → 시각(없으면 뒤) → 적은 때로 정해진다 — 끌어서 순서를 바꾸는 기능이 없고, 번호를 두면
 * 함께 고치는 사람끼리 번호가 겹친다.
 *
 * @param createdAt 적은 때. 같은 시각·시간 미정 줄의 차례를 정한다
 */
public record CourseStop(
        UUID id, LocalDate day, LocalTime time, String title, String location, String memo, OffsetDateTime createdAt) {

    /** 글이 담기는 컬럼의 폭. 사용자가 적을 수 있는 길이는 {@link CourseStopLimits}가 따로 정한다. */
    private static final int MAX_COLUMN_LENGTH = 255;

    public CourseStop {
        if (day == null) {
            throw new InvalidCourseStopException("day is required");
        }
        time = time == null ? null : time.truncatedTo(ChronoUnit.MINUTES);
        title = requiredText(title);
        location = optionalText(location);
        memo = optionalText(memo);
    }

    CourseStop changedTo(CourseStopDraft draft) {
        return new CourseStop(id, draft.day(), draft.time(), draft.title(), draft.location(), draft.memo(), createdAt);
    }

    private static String requiredText(String value) {
        String trimmed = value == null ? "" : value.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_COLUMN_LENGTH) {
            throw new InvalidCourseStopException("title must be 1.." + MAX_COLUMN_LENGTH + " characters");
        }
        return trimmed;
    }

    /** 빈 글은 없는 것이다. 빈 장소를 그대로 두면 지도가 빈 글로 찾는다. */
    private static String optionalText(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
