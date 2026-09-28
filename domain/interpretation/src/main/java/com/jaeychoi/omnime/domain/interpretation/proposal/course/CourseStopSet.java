package com.jaeychoi.omnime.domain.interpretation.proposal.course;

import java.time.LocalDate;
import java.time.LocalTime;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;

/**
 * 더할 곳, 또는 바꿀 곳에 <b>얹을 칸</b>. 바꾸기에서 빈 칸은 "안 바뀐다"이고, 더하기에서 빈 날은 여정의 첫 날이다(새 여정의 코스와
 * 같다). 날은 날짜이거나 여정의 몇째 날({@code tripDay}, 1이 첫 날)이다 — {@link CourseStopWords}와 같은 이유로, 여정을 정한 뒤에
 * 푼다({@link #on}).
 */
public record CourseStopSet(LocalDate day, Integer tripDay, LocalTime time, String title, String location) {

    public CourseStopSet {
        tripDay = tripDay != null && tripDay < 1 ? null : tripDay;
        title = title == null || title.isBlank() ? null : title.strip();
        location = location == null || location.isBlank() ? null : location.strip();
    }

    /** 몇째 날을 날짜로 푼 사본. */
    CourseStopSet on(LocalDate firstDay) {
        if (tripDay == null || day != null || firstDay == null) {
            return this;
        }
        return new CourseStopSet(firstDay.plusDays(tripDay - 1L), null, time, title, location);
    }

    /** 날을 대지 않은 더하기를 {@code firstDay}에 시각 없이 둔 사본. */
    CourseStopSet placedOn(LocalDate firstDay) {
        CourseStopSet resolved = on(firstDay);
        if (resolved.day() != null || resolved.tripDay() != null || firstDay == null) {
            return resolved;
        }
        return new CourseStopSet(firstDay, null, null, title, location);
    }

    public boolean changesAField() {
        return day != null || tripDay != null || time != null || title != null || location != null;
    }

    /** 곳 하나로 — 더하기의 새 곳. 날을 아직 풀지 못했으면 날이 비어 있다. */
    DraftCourseStop asStop() {
        return new DraftCourseStop(day, time, title, location);
    }
}
