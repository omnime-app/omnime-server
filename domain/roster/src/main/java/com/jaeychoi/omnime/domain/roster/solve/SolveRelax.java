package com.jaeychoi.omnime.domain.roster.solve;

import com.jaeychoi.omnime.domain.roster.rules.ConditionType;

/**
 * WHAT_IF가 풀어 보는 조건 하나(화면 4-1 ③ "한 달 최대 야간 14 → 16일").
 *
 * @param value 바꿀 값. 비면 그 조건을 끈다
 */
public record SolveRelax(ConditionType conditionType, Integer value) {}
