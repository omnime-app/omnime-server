package com.jaeychoi.omnime.domain.roster.solve;

import java.util.List;

/** 함께 지킬 수 없는 조건 묶음과 그 한 줄 설명 — "아래 조건을 모두 지키면 12월 나이트를 모두 채울 수 없어요." */
public record SolveConflict(List<ConflictCondition> conditions, String summary) {

    public SolveConflict {
        conditions = List.copyOf(conditions);
    }
}
