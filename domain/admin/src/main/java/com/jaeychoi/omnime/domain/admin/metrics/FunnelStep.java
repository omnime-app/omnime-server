package com.jaeychoi.omnime.domain.admin.metrics;

import java.util.List;

/**
 * 퍼널 한 단계.
 *
 * <p><b>{@code users}와 {@code events}를 함께 든다.</b> 같은 사람이 스무 번 누른 것과 스무 명이 한
 * 번씩 누른 것은 전혀 다른 이야기인데 이벤트 수만 보면 구분이 안 된다 — 이탈은 언제나 사람 수로
 * 읽고, 이벤트 수는 그 사람들이 얼마나 여러 번 시도했는지를 말한다.
 *
 * <p>{@code parts}는 여러 이벤트로 이루어진 단계에서 이벤트마다 센 것이다(한 이벤트짜리 단계는 비어
 * 있다). 한 사람이 두 이벤트를 다 보냈을 수 있으므로 parts의 사람 수 합은 {@code users}보다 클 수 있다.
 */
public record FunnelStep(String name, long users, long events, List<FunnelValueCount> parts) {

    public FunnelStep {
        parts = parts == null ? List.of() : List.copyOf(parts);
    }

    public FunnelStep(String name, long users, long events) {
        this(name, users, events, List.of());
    }
}
