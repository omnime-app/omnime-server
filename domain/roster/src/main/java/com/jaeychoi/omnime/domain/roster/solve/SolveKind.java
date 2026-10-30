package com.jaeychoi.omnime.domain.roster.solve;

/** 계산 한 번의 종류(화면 4·4-1·5절). */
public enum SolveKind {
    /** 대안 다섯 — 성격 다섯 벌의 가중치로 다섯 번 푼다(처음부터 다시 짜기·다른 대안 더 보기도 이것). */
    FULL,
    /** 빈 칸만 채우기 — 있는 칸을 고정하고 빈 칸·어긴 칸만 다시 계산해 하나를 낸다. */
    FILL,
    /** 하나를 풀면 만들 수 있는지 — 조건 하나만 바꿔 되는지만 짧게 본다. 고를 대안을 남기지 않는다. */
    WHAT_IF
}
