package com.jaeychoi.omnime.domain.interpretation.proposal.course;

import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;

/**
 * 코스 고치기의 한 줄 — 더하기·바꾸기·빼기 중 하나.
 *
 * <ul>
 *   <li>{@code said} — 바꾸기·빼기가 <b>가리킨 말</b>. 더하기에는 없다.
 *   <li>{@code set} — 더하기면 새 곳 자체, 바꾸기면 <b>바꿀 칸만</b>(빈 칸은 "안 바뀐다"). 빼기에는 없다. 더하기의 날이 비어 있으면
 *       여정의 첫 날에 시각 없이 선다 — 대상을 정하기 전이면 수락할 때 정한 여정의 첫 날이다.
 *   <li>{@code stopId}·{@code before} — 서버가 찾아 맞춘 줄과 그때의 값. 카드가 "안목 카페 10:00 → 11:00"을 그리는 재료다. 대상을
 *       정하기 전(고를 후보를 내민 제안)에는 비어 있고, 수락할 때 고른 여정에서 찾는다.
 * </ul>
 *
 * <p><b>줄은 id로 기억한다.</b> 코스 줄의 id는 고쳐도 그대로라(하위 작업과 다르다), 제안이 기다리는 동안 사용자가 그 곳의 시각을
 * 바꿔도 같은 줄을 가리킨다. 그사이 지워졌으면 그 줄만 건너뛴다.
 */
public record CourseEdit(Kind kind, CourseStopWords said, CourseStopSet set, UUID stopId, DraftCourseStop before) {

    public enum Kind {
        ADD,
        CHANGE,
        REMOVE
    }

    public static CourseEdit add(CourseStopSet stop) {
        return new CourseEdit(Kind.ADD, null, stop, null, null);
    }

    public static CourseEdit change(CourseStopWords said, CourseStopSet set) {
        return new CourseEdit(Kind.CHANGE, said, set, null, null);
    }

    public static CourseEdit remove(CourseStopWords said) {
        return new CourseEdit(Kind.REMOVE, said, null, null, null);
    }

    /** 몇째 날을 여정의 {@code firstDay}에서 푼 사본. 날을 대지 않은 더하기는 첫 날에 둔다. */
    CourseEdit on(LocalDate firstDay) {
        return new CourseEdit(
                kind,
                said == null ? null : said.on(firstDay),
                set == null ? null : kind == Kind.ADD ? set.placedOn(firstDay) : set.on(firstDay),
                stopId,
                before);
    }

    /** 찾은 줄에 맞춘 사본. */
    CourseEdit matchedTo(CourseStopLine line) {
        return new CourseEdit(kind, said, set, line.id(), line.values());
    }

    /**
     * 반영한 뒤의 그 곳. 더하기면 새 곳, 바꾸기면 맞춘 줄에 바꿀 칸을 얹은 것이다. 빼기와, 아직 줄을 맞추지 않은 바꾸기에는 없다.
     */
    public DraftCourseStop after() {
        return switch (kind) {
            case ADD -> set.asStop();
            case REMOVE -> null;
            case CHANGE -> before == null
                    ? null
                    : new DraftCourseStop(
                            set.day() != null ? set.day() : before.day(),
                            set.time() != null ? set.time() : before.time(),
                            set.title() != null ? set.title() : before.title(),
                            set.location() != null ? set.location() : before.location());
        };
    }

    /** 맞춘 바꾸기가 실제로 무엇을 바꾸는지. 이미 그 날·그 시각이면 바꿀 것이 없다. */
    boolean changesSomething() {
        return kind != Kind.CHANGE || before == null || !before.equals(after());
    }
}
