package com.jaeychoi.omnime.domain.roster.swap;

/** 근무 바꾸기의 세 가지(화면 1절). */
public enum SwapKind {
    /** 맞교환 — 내 근무 하나와 동료의 근무 하나를 서로 바꾼다. */
    SWAP,
    /** 넘기기 — 그날 쉬는 동료 한 사람에게 내 근무를 준다. */
    GIVE,
    /** 대신할 사람 찾기 — 맡을 수 있는 사람 모두에게 묻고 먼저 맡겠다고 한 한 사람이 맡는다. */
    OPEN_CALL
}
