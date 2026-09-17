package com.jaeychoi.omnime.domain.admin.usage;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.FunnelBreakdown;

/**
 * 행동 이벤트 하나. {@code tab}은 그 행동이 주로 일어나는 자리이고, 여러 탭에서 일어나는 것은
 * {@code common}이다 — 그런 행동이 실제로 어느 탭에서 왔는지는 {@code from} 분해가 말한다.
 */
public record TabAction(String tab, String name, long users, long events, List<FunnelBreakdown> breakdowns) {}
