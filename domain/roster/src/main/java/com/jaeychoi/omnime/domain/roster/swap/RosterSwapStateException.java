package com.jaeychoi.omnime.domain.roster.swap;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 근무 바꾸기의 지금 상태에서는 할 수 없는 일이다(409). */
public class RosterSwapStateException extends DomainException {

    public enum Reason {
        /** 이 근무표는 근무 바꾸기를 꺼 두었다 — 새 요청을 받지 않는다. */
        DISABLED,
        /** 이 근무(또는 상대의 근무)에 열린 요청이 이미 있다(W4). */
        SHIFT_BUSY,
        /** 마감(가장 이른 근무 시작 − 바꿀 수 있는 때)이 지났다. 열린 요청이었으면 EXPIRED로 닫았다. */
        EXPIRED,
        /** 근무표가 바뀌었거나 사람이 떠나 요청을 STALE로 닫았다 — "근무표가 바뀌어 근무 바꾸기가 닫혔어요." */
        STALE,
        /** 이 일을 할 수 있는 상태가 아니다 — 이미 답했거나 닫혔거나, 이 사람이 할 수 있는 단계가 아니다. 지금 상태를 함께 준다. */
        NOT_ALLOWED
    }

    private final Reason reason;
    private final SwapStatus status;

    /** @param status 요청의 지금 상태. 요청을 만들기 전이면 비어 있다 */
    public RosterSwapStateException(UUID swapId, SwapStatus status, Reason reason) {
        super(
                swapId == null
                        ? "roster swap refused: " + reason
                        : "roster swap " + swapId + " is " + status + ": " + reason);
        this.reason = reason;
        this.status = status;
    }

    public Reason reason() {
        return reason;
    }

    public SwapStatus status() {
        return status;
    }
}
