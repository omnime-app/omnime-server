package com.jaeychoi.omnime.domain.interpretation.proposal.course;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;

/**
 * 여정에 이미 있는 코스 한 줄을 해석이 보는 모양. 확정 쪽 {@code CourseStop}에서 메모·적은 때를 뺀 것이다 — 모델도 카드도 메모를
 * 보지 않는다. {@code id}는 확정 줄의 id이고, 아직 수락하지 않은 새 여정 제안의 코스를 볼 때는 비어 있다.
 */
public record CourseStopLine(UUID id, LocalDate day, LocalTime time, String title, String location) {

    public DraftCourseStop values() {
        return new DraftCourseStop(day, time, title, location);
    }
}
