package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;

/**
 * 서버가 정해 둔 대상({@link ScheduleReference#scheduleId()})을 이 사람이 <b>이 조치로 고칠 수 있는지</b> 본다. 찾지 않는다 —
 * 에이전트가 도구로 일정을 보고 골랐고(도구가 참조를 풀어 권한까지 본 id), 분석은 사용자가 열어 놓고 부른 일정이다. 점수도
 * 문턱도 없다.
 *
 * <ul>
 *   <li>고칠 수 없으면(없음·지움·보기만·가져온 일정) 못 찾음. 가르지 않는다 — 남의 일정이 있는지를 알려 주게 된다
 *   <li><b>취소는 소유자의 일정만</b>이다. 함께 편집하는 사람도 고칠 수는 있지만 지우기는 소유자만이라, 받으면 넣을 수 없는
 *       제안이 된다
 *   <li>하위 작업인데 할 일 종류가 아니면 {@link ScheduleTargetResolution#notTodo()}
 *   <li>다른 사람에게 닿는 대상이면(모임 일정·함께하는 일정) 그 표시를 싣는다 — 그런 제안은 자동으로 반영하지 않는다
 * </ul>
 *
 * <p>정해 둔 대상이 없는 조건(이름·날짜만)은 못 찾음이다. 대상을 찾는 일은 에이전트가 도구로 한다(2026-10-27 결정).
 */
public class CheckFixedScheduleTarget {

    private final ScheduleTargetFinder schedules;

    public CheckFixedScheduleTarget(ScheduleTargetFinder schedules) {
        this.schedules = schedules;
    }

    public ScheduleTargetResolution check(UUID userId, ProposalType type, ScheduleReference reference) {
        if (reference == null || !reference.isFixed()) {
            return ScheduleTargetResolution.notFound();
        }
        Optional<ScheduleTargetFinder.WritableTarget> found = schedules.findWritable(userId, reference);
        if (type == ProposalType.CANCEL) {
            found = found.filter(target -> !target.candidate().shared());
        }
        if (found.isEmpty()) {
            return ScheduleTargetResolution.notFound();
        }
        if (type != null && type.touchesSteps() && !found.get().todo()) {
            return ScheduleTargetResolution.notTodo();
        }
        return ScheduleTargetResolution.resolved(
                found.get().candidate(), found.get().reachesOthers());
    }
}
