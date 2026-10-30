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
        /** 대신할 사람 찾기에 물을 사람이 없다 — "맡을 수 있는 사람이 없어요." 요청을 만들지 않는다. */
        NO_CANDIDATES,
        /**
         * 모임장에게 알리려 했는데 지금 맡을 수 있는 사람이 있다 — 대신할 사람 찾기로 묻는다. 물을 사람이 0명일 때만 요청 없이 모임장에게 알린다(화면
         * 2-2 ①).
         */
        HAS_CANDIDATES,
        /** 모임장 자신의 근무다 — 알릴 모임장이 따로 없다. 모임장은 근무표 편집으로 바로 바꾼다(Q7). */
        OWNER_EDITS,
        /** 대신할 사람 찾기를 다른 물은 사람이 먼저 맡았다 — "다른 멤버가 맡았어요." 지금 상태는 주지 않는다. */
        TAKEN,
        /**
         * 대신할 사람 찾기의 물은 사람이 지금은 맡을 수 없다 — 그사이 그날 근무가 생겼거나, 그 포지션을 할 수 없게 됐거나, 그날 "안 돼요"를 냈다. 요청은
         * 그대로다.
         */
        CANNOT_TAKE,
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
