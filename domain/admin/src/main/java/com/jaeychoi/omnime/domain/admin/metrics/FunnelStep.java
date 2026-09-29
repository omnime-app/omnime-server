package com.jaeychoi.omnime.domain.admin.metrics;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 퍼널 한 단계.
 *
 * <p><b>{@code users}와 {@code events}를 함께 든다.</b> 같은 사람이 스무 번 누른 것과 스무 명이 한
 * 번씩 누른 것은 전혀 다른 이야기인데 이벤트 수만 보면 구분이 안 된다 — 이탈은 언제나 사람 수로
 * 읽고, 이벤트 수는 그 사람들이 얼마나 여러 번 시도했는지를 말한다.
 *
 * <p>{@code parts}는 여러 이벤트로 이루어진 단계에서 이벤트마다 센 것이다(한 이벤트짜리 단계는 비어
 * 있다). 한 사람이 두 이벤트를 다 보냈을 수 있으므로 parts의 사람 수 합은 {@code users}보다 클 수 있다.
 *
 * <p>{@code rate}는 앞 단계 사람 수에 대한 이 단계 사람 수다({@link #withRates}). 퍼널로 내보내는 응답만 채우고, 저장소가 센 그대로의
 * 단계는 비어 있다.
 */
public record FunnelStep(String name, long users, long events, List<FunnelValueCount> parts, Optional<Double> rate) {

    public FunnelStep {
        parts = parts == null ? List.of() : List.copyOf(parts);
        rate = rate == null ? Optional.empty() : rate;
    }

    public FunnelStep(String name, long users, long events, List<FunnelValueCount> parts) {
        this(name, users, events, parts, Optional.empty());
    }

    public FunnelStep(String name, long users, long events) {
        this(name, users, events, List.of());
    }

    /**
     * 단계마다 {@code rate}를 단다 — <b>바로 앞 단계 사람 수에 대한 이 단계 사람 수</b>. 첫 단계와 앞 단계가 0명인 단계는 비어
     * 있다(JSON {@code null}). 비율을 서버가 내는 이유는 콘솔마다 분모를 다르게 잡으면 같은 퍼널이 화면마다 다른 숫자가 되기
     * 때문이다.
     */
    public static List<FunnelStep> withRates(List<FunnelStep> steps) {
        List<FunnelStep> rated = new ArrayList<>(steps.size());
        for (int i = 0; i < steps.size(); i++) {
            FunnelStep step = steps.get(i);
            Optional<Double> rate = i == 0 || steps.get(i - 1).users() == 0
                    ? Optional.empty()
                    : Optional.of((double) step.users() / steps.get(i - 1).users());
            rated.add(new FunnelStep(step.name(), step.users(), step.events(), step.parts(), rate));
        }
        return List.copyOf(rated);
    }
}
