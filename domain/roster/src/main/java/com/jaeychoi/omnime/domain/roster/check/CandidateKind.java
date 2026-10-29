package com.jaeychoi.omnime.domain.roster.check;

/** 부족 경고 시트의 사람 분류(화면 5절). 시트는 이 차례로 보인다. */
public enum CandidateKind {
    /** 그날 쉬고, 그 포지션을 할 수 있고, 넣어도 반드시 지킬 조건을 하나도 어기지 않는다. */
    CAN_ADD,
    /** 그날 다른 근무에 있는데 이 칸으로 옮길 수 있고, 비는 칸을 바로 채울 사람이 있다. */
    SWAP,
    /** 넣으면 조건을 어긴다(휴무 희망 포함 — 신청이 생기면). 무엇을 어기는지 함께 준다. */
    IGNORE_CONDITIONS,
    /** 넣을 수 없다 — 그 포지션을 할 수 없다("안 돼요"는 신청이 생기면 여기에 더한다). */
    CANNOT
}
