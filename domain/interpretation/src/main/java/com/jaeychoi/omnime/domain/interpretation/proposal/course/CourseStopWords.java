package com.jaeychoi.omnime.domain.interpretation.proposal.course;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 사용자가 코스의 한 곳을 <b>가리킨 말</b> — 이름과, 말했으면 날·시각. "둘째 날 3시 카페"의 날·시각은 바꿀 값이 아니라 여럿 중
 * 하나를 고르는 조건이다({@link CourseEdits}). 모델은 사용자의 코스를 볼 수 없어 실제 줄을 모른다 — 줄은 서버가 찾는다.
 *
 * <p>날은 날짜({@code day})이거나 <b>여정의 몇째 날</b>({@code tripDay}, 1이 첫 날)이다. 모델은 있는 여정의 기간을 모르므로
 * "둘째 날"을 날짜로 풀 수 없다 — 여정을 정한 뒤 서버가 푼다({@link #on}).
 */
public record CourseStopWords(String title, LocalDate day, Integer tripDay, LocalTime time) {

    public CourseStopWords {
        title = title == null || title.isBlank() ? null : title.strip();
        tripDay = tripDay != null && tripDay < 1 ? null : tripDay;
    }

    /** 몇째 날을 {@code firstDay}(여정의 첫 날)에서 센 날짜로 푼 사본. 날짜를 말했거나 날을 말하지 않았으면 그대로다. */
    CourseStopWords on(LocalDate firstDay) {
        if (tripDay == null || day != null || firstDay == null) {
            return this;
        }
        return new CourseStopWords(title, firstDay.plusDays(tripDay - 1L), null, time);
    }
}
