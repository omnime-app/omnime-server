package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;

/**
 * 한 사용자의 이번 구간 AI 일정 변환 사용량.
 *
 * <p>{@code periodStartsAt}은 지금 세기 시작한 시각이다 — 달의 첫날이거나, 그 뒤에 관리자가 초기화했으면 그
 * 시각이다. {@code lastResetAt}은 이번 구간 안에서 초기화한 시각이고, 없으면 {@code null}이다.
 */
public record InterpretationUsage(
        long used, int limit, Instant periodStartsAt, Instant resetsAt, Instant lastResetAt) {}
