package com.jaeychoi.omnime.domain.schedule.course;

import java.util.List;
import java.util.UUID;

/**
 * 한 번에 반영하는 코스 고치기 — 더할 곳, 바꿀 곳, 뺄 곳. AI 제안 "코스 고치기"를 수락할 때 온다({@link ReviseCourse}).
 *
 * <p>바꿀 곳·뺄 곳은 <b>줄 id로</b> 가리킨다. 코스 줄의 id는 고쳐도 그대로라(하위 작업과 다르다) 제안이 기다리는 동안에도 같은 줄을
 * 가리킨다.
 */
public record CourseRevision(List<CourseStopDraft> additions, List<Change> changes, List<UUID> removals) {

    public CourseRevision {
        additions = additions == null ? List.of() : List.copyOf(additions);
        changes = changes == null ? List.of() : List.copyOf(changes);
        removals = removals == null ? List.of() : List.copyOf(removals);
    }

    public boolean isEmpty() {
        return additions.isEmpty() && changes.isEmpty() && removals.isEmpty();
    }

    /** 줄 하나를 통째로 바꾼다. 메모는 {@code draft}가 아니라 그 줄의 것을 지킨다({@link ReviseCourse}). */
    public record Change(UUID stopId, CourseStopDraft draft) {}
}
