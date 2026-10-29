package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSearch;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;

/**
 * 변경·취소·하위 작업이 가리킨 일정을 확인한 답. 대상은 <b>찾지 않는다</b> — 에이전트가 도구로 보고 골랐거나 분석이 열어 둔
 * 일정이다({@link CheckFixedScheduleTarget}). 셋 중 하나다.
 *
 * <ul>
 *   <li>{@link #resolved} — 이 사람이 고칠 수 있는 일정이다.
 *   <li>{@link #notTodo} — 고칠 수 있지만 할 일 종류가 아니라 하위 작업을 담을 수 없다.
 *   <li>{@link #notFound} — 가리킨 일정이 없거나 고칠 수 없다. 가르지 않는다 — 가르면 남의 일정이 있는지를 알려 준다.
 * </ul>
 *
 * <p>{@code recurring}은 대상이 <b>반복 계열</b>인지다. 계열을 바꾸면 모든 회차가 함께 바뀌므로 그런 제안은 자동으로 반영하지
 * 않는다. {@code snapshots}는 정할 때 대상의 시각이다 — 수락할 때 그 사이 바뀌었는지 본다.
 *
 * <p>{@code reachesOthers}는 대상을 고치거나 지우면 <b>다른 사람에게도 닿는지</b>다(모임 일정, 함께하는 사람이 있는 일정, 함께 편집하는
 * 남의 일정). 그런 제안도 자동으로 반영하지 않는다 — 바로 하는 것은 나에게만 닿는 일이다(기획 2026-10-29).
 */
public record ScheduleTargetResolution(
        List<UUID> scheduleIds,
        boolean recurring,
        Map<UUID, TargetSnapshot> snapshots,
        boolean notATodo,
        boolean reachesOthers) {

    private static final ScheduleTargetResolution NOT_FOUND =
            new ScheduleTargetResolution(List.of(), false, Map.of(), false, false);

    private static final ScheduleTargetResolution NOT_A_TODO =
            new ScheduleTargetResolution(List.of(), false, Map.of(), true, false);

    public ScheduleTargetResolution {
        scheduleIds = scheduleIds == null ? List.of() : List.copyOf(scheduleIds);
        snapshots = snapshots == null ? Map.of() : Map.copyOf(snapshots);
    }

    /** 나에게만 닿는 대상. */
    static ScheduleTargetResolution resolved(ScheduleTargetCandidate target) {
        return resolved(target, target.shared());
    }

    static ScheduleTargetResolution resolved(ScheduleTargetCandidate target, boolean reachesOthers) {
        return new ScheduleTargetResolution(
                List.of(target.scheduleId()),
                target.recurring(),
                Map.of(target.scheduleId(), target.snapshot()),
                false,
                reachesOthers);
    }

    public static ScheduleTargetResolution notFound() {
        return NOT_FOUND;
    }

    static ScheduleTargetResolution notTodo() {
        return NOT_A_TODO;
    }

    public boolean isResolved() {
        return !scheduleIds.isEmpty();
    }

    /** 대상을 정하지 못했을 때 사용자에게 묻는 이유. 정했으면 비어 있다 — 그때 묻는지는 자동화 설정이 정한다. */
    public ProposalReviewReason unresolvedReason() {
        return isResolved() ? null : ProposalReviewReason.TARGET_NOT_FOUND;
    }

    /** 이 결과를 제안에 남길 모양. */
    public TargetSearch searchOf(ScheduleReference reference) {
        return new TargetSearch(reference, snapshots);
    }
}
