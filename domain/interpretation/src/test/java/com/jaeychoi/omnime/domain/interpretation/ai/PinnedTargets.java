package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;

/**
 * 시험의 대상 확인. 모델 모양 그대로의 일({@code reference}에 이름·날짜)을 넣는 시험은 그 일이 <b>이 일정을 못 박아 온 것</b>으로
 * 친다 — 에이전트가 도구로 보고 고른 상태다. 제안 규칙(자동화·반복·애매함·하위 작업)만 본다.
 */
final class PinnedTargets extends CheckFixedScheduleTarget {

    private final ScheduleTargetCandidate pinned;
    private final boolean todo;

    private PinnedTargets(ScheduleTargetCandidate pinned, boolean todo) {
        super((userId, reference, limit) -> List.of());
        this.pinned = pinned;
        this.todo = todo;
    }

    /** 가리킨 일정이 하나도 없다 — 변경·취소는 {@code TARGET_NOT_FOUND}로 남는다. */
    static CheckFixedScheduleTarget none() {
        return new CheckFixedScheduleTarget((userId, reference, limit) -> List.of());
    }

    /** 어떤 조건이 와도 이 일정을 가리킨다. 할 일 종류로 친다. */
    static PinnedTargets to(ScheduleTargetCandidate pinned) {
        return new PinnedTargets(pinned, true);
    }

    /** 어떤 조건이 와도 이 일정을 가리키되, 할 일 종류가 아니다. */
    static PinnedTargets toNonTodo(ScheduleTargetCandidate pinned) {
        return new PinnedTargets(pinned, false);
    }

    @Override
    public ScheduleTargetResolution check(
            UUID userId, ProposalType type, ScheduleReference reference, boolean ownRemindersOnly) {
        if (reference == null) {
            return ScheduleTargetResolution.notFound();
        }
        if (type != null && type.touchesSteps() && !todo) {
            return ScheduleTargetResolution.notTodo();
        }
        return ScheduleTargetResolution.resolved(pinned);
    }
}
