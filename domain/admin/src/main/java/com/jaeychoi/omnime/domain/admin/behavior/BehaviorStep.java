package com.jaeychoi.omnime.domain.admin.behavior;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 행동 퍼널의 한 단계 — 이벤트 하나, 그리고 그 이벤트의 속성 하나가 정해진 값인 것만 고르는 조건(선택). 온보딩의 장면들이 모두
 * {@code onboarding_scene_viewed} 한 이벤트라 이름만으로는 단계를 가를 수 없다.
 *
 * <p>{@code orEvents}가 있으면 그 이벤트 중 <b>하나라도</b> 보낸 사람이 이 단계에 온 것이다 — 모임 참여는 바로 들어오기
 * ({@code team_joined})와 가입 신청({@code team_join_requested}) 어느 쪽으로든 끝난다.
 */
public record BehaviorStep(
        String name, String event, Optional<String> propKey, Optional<String> propValue, List<String> orEvents) {

    public BehaviorStep {
        orEvents = orEvents == null ? List.of() : List.copyOf(orEvents);
    }

    public BehaviorStep(String name, String event, Optional<String> propKey, Optional<String> propValue) {
        this(name, event, propKey, propValue, List.of());
    }

    public static BehaviorStep of(String name, String event) {
        return new BehaviorStep(name, event, Optional.empty(), Optional.empty());
    }

    public static BehaviorStep where(String name, String event, String propKey, String propValue) {
        return new BehaviorStep(name, event, Optional.of(propKey), Optional.of(propValue));
    }

    /** 이 이벤트들 중 하나라도. 속성 조건은 걸지 않는다. */
    public static BehaviorStep anyOf(String name, String event, String... others) {
        return new BehaviorStep(name, event, Optional.empty(), Optional.empty(), List.of(others));
    }

    /** 이 단계로 세는 이벤트 전부 — {@code event}가 먼저. */
    public List<String> events() {
        List<String> all = new ArrayList<>();
        all.add(event);
        all.addAll(orEvents);
        return List.copyOf(all);
    }
}
