package com.jaeychoi.omnime.domain.roster.rules;

import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException.Reason;

/**
 * 근무 규칙의 "근무 바꾸기" 묶음(화면 6절, 서버 설계 2절). 근무표는 다른 규칙처럼 고를 때 이것을 복사해 든다. 이 묶음을 고쳐도 열린 요청은
 * 그대로다(W2) — 요청은 만들 때의 승인 여부와 마감을 제 줄에 적어 둔다.
 *
 * @param enabled 멤버끼리 근무 바꾸기를 할 수 있다. 끄면 새 요청을 받지 않는다(근무 상세에 "근무 바꾸기"가 없다)
 * @param ownerApproval 상대가 수락한 뒤 모임장이 승인해야 바뀐다. 끄면 상대가 수락하는 순간 바뀐다(Q1)
 * @param lockHours 근무 시작 몇 시간 전까지 바꿀 수 있나(Q2). 요청의 마감은 걸린 칸 중 가장 이른 근무 시작에서 이만큼 뺀 때다
 */
public record SwapRules(boolean enabled, boolean ownerApproval, int lockHours) {

    /** 없던 근무 규칙을 읽을 때 채우는 값 — 켬, 모임장 승인 켬, 24시간 전까지(Q1·Q2). */
    public static final SwapRules DEFAULT = new SwapRules(true, true, 24);

    /** 마감을 근무 시작 일주일 전보다 앞으로 당기지 않는다. */
    public static final int MAX_LOCK_HOURS = 168;

    public SwapRules {
        if (lockHours < 0 || lockHours > MAX_LOCK_HOURS) {
            throw new InvalidRuleBookException(
                    Reason.SWAP_LOCK_HOURS_OUT_OF_RANGE, "swap lock hours must be 0-" + MAX_LOCK_HOURS);
        }
    }
}
