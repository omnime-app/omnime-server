package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourses;

/**
 * 코스 고치기가 가리키는 <b>여정</b>을 확인한다. 코스는 여정에만 있으므로 여정이 아닌 일정은 대상이 되지 않는다. 찾지 않는다 — 가리킨
 * 일정은 정해져 온다.
 *
 * <ul>
 *   <li><b>분석이 열어 둔 일정</b>({@code pointed})이면 그것 — 코스를 고칠 수 있는 여정일 때만.
 *   <li><b>에이전트가 고른 일정</b>(못 박은 {@code reference})이면 이 사람이 고칠 수 있는 여정일 때만.
 *   <li>그 밖에는 못 찾음이다.
 * </ul>
 */
record CourseTargets(CheckFixedScheduleTarget targets, ItineraryCourses courses) {

    /**
     * @param reference 가리킨 조건. 에이전트의 제안이면 고른 일정으로 못 박혀 있다
     * @param pointed 분석이 열어 둔 일정. 없으면 비어 있다
     */
    Found find(UUID userId, ScheduleReference reference, UUID pointed) {
        if (pointed != null) {
            Optional<ItineraryCourse> course = courses.courseOf(userId, pointed);
            if (course.isPresent()) {
                ScheduleReference fixed =
                        (reference == null ? ScheduleReference.fixed(pointed) : reference.fixedTo(pointed));
                return Found.resolved(course.get(), fixed);
            }
        }
        ScheduleTargetResolution checked = targets.check(userId, ProposalType.EDIT_COURSE, reference);
        if (checked.isResolved()) {
            Optional<ItineraryCourse> course =
                    courses.courseOf(userId, checked.scheduleIds().getFirst());
            if (course.isPresent()) {
                return Found.resolved(course.get(), reference, checked.reachesOthers());
            }
        }
        return new Found(ScheduleTargetResolution.notFound(), reference, null);
    }

    private static ScheduleTargetCandidate candidateOf(ItineraryCourse course) {
        return new ScheduleTargetCandidate(
                course.scheduleId(),
                course.title(),
                null,
                course.startAt(),
                course.endAt(),
                true,
                InterpretationOrigin.direct(),
                false,
                false);
    }

    /**
     * 확인한 결과.
     *
     * @param reference 제안에 남길 조건. 분석이 열어 둔 일정이면 그 일정으로 못 박은 것이다
     * @param course 대상이 정해졌으면 그 여정의 지금 코스. 아니면 비어 있다
     */
    record Found(ScheduleTargetResolution target, ScheduleReference reference, ItineraryCourse course) {

        static Found resolved(ItineraryCourse course, ScheduleReference reference) {
            return resolved(course, reference, false);
        }

        /** @param reachesOthers 그 여정이 다른 사람에게도 닿는가(모임 일정·함께하는 일정) */
        static Found resolved(ItineraryCourse course, ScheduleReference reference, boolean reachesOthers) {
            return new Found(ScheduleTargetResolution.resolved(candidateOf(course), reachesOthers), reference, course);
        }
    }
}
