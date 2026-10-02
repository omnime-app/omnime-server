package com.jaeychoi.omnime.domain.admin.behavior;

import java.util.Optional;

/**
 * 행동 퍼널의 한 단계 — 이벤트 하나, 그리고 그 이벤트의 속성 하나가 정해진 값인 것만 고르는 조건(선택). 온보딩의 장면들이 모두
 * {@code onboarding_scene_viewed} 한 이벤트라 이름만으로는 단계를 가를 수 없다.
 */
public record BehaviorStep(String name, String event, Optional<String> propKey, Optional<String> propValue) {

    public static BehaviorStep of(String name, String event) {
        return new BehaviorStep(name, event, Optional.empty(), Optional.empty());
    }

    public static BehaviorStep where(String name, String event, String propKey, String propValue) {
        return new BehaviorStep(name, event, Optional.of(propKey), Optional.of(propValue));
    }
}
