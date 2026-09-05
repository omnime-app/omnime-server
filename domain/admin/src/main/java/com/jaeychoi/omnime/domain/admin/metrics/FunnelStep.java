package com.jaeychoi.omnime.domain.admin.metrics;

/**
 * 퍼널 한 단계.
 *
 * <p><b>{@code users}와 {@code events}를 함께 든다.</b> 같은 사람이 스무 번 누른 것과 스무 명이 한
 * 번씩 누른 것은 전혀 다른 이야기인데 이벤트 수만 보면 구분이 안 된다 — 이탈은 언제나 사람 수로
 * 읽고, 이벤트 수는 그 사람들이 얼마나 여러 번 시도했는지를 말한다.
 */
public record FunnelStep(String name, long users, long events) {}
