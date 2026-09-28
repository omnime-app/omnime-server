package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetNotFoundReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourses;

/**
 * 코스 고치기가 가리키는 <b>여정</b>을 찾는다. 코스는 여정에만 있으므로 여정이 아닌 일정은 대상도 후보도 되지 않는다.
 *
 * <ul>
 *   <li><b>앞 턴 번호로 가리킨 일정</b>이면 그것 — 코스를 고칠 수 있는 여정일 때만. 아니면 함께 온 조건으로 찾는다.
 *   <li><b>여행 이름을 말했으면</b>({@code target.query}) 다른 변경과 같은 대상 찾기로 찾고, 대상·후보 중 여정만 남긴다. 후보가
 *       여정 하나로 줄면 그것이 대상이다 — 코스 고치기는 언제나 확인을 받으므로 사용자가 카드에서 본다.
 *   <li><b>곳만 말했으면</b>("초당 순두부 빼줘") 진행 중이거나 다가올 여정 중 코스에 그 곳이 있는 것을 찾는다(2026-09-29 결정 D10).
 *       하나면 대상, 여럿이면 고를 후보, 없으면 못 찾음이다. 함께 편집하는 여정도 든다.
 * </ul>
 *
 * <p>여행 이름을 말했는데 그 여정을 못 찾았으면 곳으로 다시 찾지 않는다 — "제주 여행 경포대 빼줘"가 강릉 여정을 고치자고 내밀면
 * 사용자가 한 말과 다른 여정이다.
 */
record CourseTargets(ResolveScheduleTarget targets, ItineraryCourses courses, int maximumCandidates) {

    /**
     * @param reference 모델이 적은 조건(여행 이름). 없거나 아무것도 가리키지 못할 수 있다
     * @param pointed 앞 턴 번호가 가리킨 일정. 없으면 비어 있다
     * @param edits 가리킨 곳들 — 곳만 말한 요청이 여정을 고르는 재료다
     */
    Found find(
            UUID userId,
            ScheduleReference reference,
            UUID pointed,
            CourseEdits edits,
            ZonedDateTime now,
            InterpretationOrigin origin) {
        if (pointed != null) {
            Optional<ItineraryCourse> course = courses.courseOf(userId, pointed);
            if (course.isPresent()) {
                ScheduleReference fixed =
                        (reference == null ? ScheduleReference.fixed(pointed) : reference.fixedTo(pointed));
                return Found.resolved(course.get(), fixed);
            }
        }
        if (reference != null && reference.describesTarget()) {
            return named(userId, reference, now, origin);
        }
        return byStops(userId, reference, edits, now);
    }

    /** 여행 이름으로 찾은 대상·후보 중 여정만 남긴다. */
    private Found named(UUID userId, ScheduleReference reference, ZonedDateTime now, InterpretationOrigin origin) {
        ScheduleTargetResolution found =
                targets.resolve(userId, ProposalType.EDIT_COURSE, reference, now.toOffsetDateTime(), origin);
        if (found.isResolved()) {
            List<ItineraryCourse> itineraries = found.scheduleIds().stream()
                    .map(scheduleId -> courses.courseOf(userId, scheduleId))
                    .flatMap(Optional::stream)
                    .toList();
            return itineraries.size() == 1
                    ? Found.resolved(itineraries.getFirst(), reference)
                    : Found.of(
                            ScheduleTargetResolution.notFound(TargetNotFoundReason.NOTHING_THERE, List.of()),
                            reference);
        }
        if (found.isAmbiguous()) {
            List<ScheduleTargetCandidate> itineraries = found.candidates().stream()
                    .filter(candidate ->
                            courses.courseOf(userId, candidate.scheduleId()).isPresent())
                    .toList();
            if (itineraries.size() == 1) {
                return Found.resolved(
                        courses.courseOf(userId, itineraries.getFirst().scheduleId())
                                .orElseThrow(),
                        reference);
            }
            return itineraries.isEmpty()
                    ? Found.of(
                            ScheduleTargetResolution.notFound(TargetNotFoundReason.NOTHING_THERE, List.of()), reference)
                    : Found.of(ScheduleTargetResolution.ambiguous(itineraries), reference);
        }
        return Found.of(found, reference);
    }

    /** 곳만 말한 요청 — 그 곳을 코스에 가진, 진행 중이거나 다가올 여정. */
    private Found byStops(UUID userId, ScheduleReference reference, CourseEdits edits, ZonedDateTime now) {
        List<ItineraryCourse> holding = courses.ongoingOrUpcoming(userId, now.toLocalDate()).stream()
                .filter(edits::pointsInto)
                .toList();
        if (holding.size() == 1) {
            return Found.resolved(holding.getFirst(), reference);
        }
        if (holding.isEmpty()) {
            // 가리킨 곳이 하나도 없으면(더하기뿐) 찾아볼 근거가 없다 — "없다"고 단정하지 않는다.
            boolean pointsAtStops = edits.lines().stream().anyMatch(line -> line.said() != null);
            return Found.of(
                    pointsAtStops
                            ? ScheduleTargetResolution.notFound(TargetNotFoundReason.NOTHING_THERE, List.of())
                            : ScheduleTargetResolution.notFound(),
                    reference);
        }
        List<ScheduleTargetCandidate> offered = holding.stream()
                .limit(maximumCandidates)
                .map(CourseTargets::candidateOf)
                .toList();
        return Found.of(
                offered.size() < holding.size()
                        ? ScheduleTargetResolution.tooManyTargets(offered)
                        : ScheduleTargetResolution.ambiguous(offered),
                reference);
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
     * 찾은 결과.
     *
     * @param reference 제안에 남길 조건. 번호로 정했으면 그 일정으로 못 박은 것이다
     * @param course 대상이 정해졌으면 그 여정의 지금 코스. 아니면 비어 있다
     */
    record Found(ScheduleTargetResolution target, ScheduleReference reference, ItineraryCourse course) {

        static Found resolved(ItineraryCourse course, ScheduleReference reference) {
            return new Found(ScheduleTargetResolution.resolved(List.of(candidateOf(course))), reference, course);
        }

        static Found of(ScheduleTargetResolution target, ScheduleReference reference) {
            return new Found(target, reference, null);
        }
    }
}
