package com.jaeychoi.omnime.domain.roster.solve;

/**
 * 끝난 계산이 무엇을 알아냈나(화면 4-1). "만들 수 없어요"는 {@link #PROVEN_IMPOSSIBLE}일 때만 말한다 — 나머지는 "찾지 못했어요"다.
 */
public enum SolveOutcome {
    /** 반드시 지킬 조건을 모두 지키는 근무표를 찾았다. */
    FOUND,
    /** 풀이기가 답이 없음을 증명했다 — 함께 지킬 수 없는 조건 묶음이 있다(③). */
    PROVEN_IMPOSSIBLE,
    /** 시간 안에 찾지 못했다 — 있는지 없는지 모른다(④). 조건을 가장 적게 어긴 근무표 하나를 함께 낸다. */
    TIMED_OUT,
    /** 신청 때문에 그날 칸을 채울 사람이 모자라다(②) — 풀이기를 돌리지 않았다. */
    SHORTAGE
}
