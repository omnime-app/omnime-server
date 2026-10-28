package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 도구가 돌려주는 것. 관문이 이것을 모델용 글로 바꾼다.
 *
 * @param entities 찾은 것들. 하나하나 다시 검사받고 참조로 바뀐다
 * @param notes 개수·요약 같은 덧말. id를 담으면 안 된다 — 담으면 관문이 실행을 멈춘다
 */
public record ToolOutput(List<ToolEntity> entities, Map<String, Object> notes) {
    public ToolOutput {
        entities = List.copyOf(entities);
        notes = Collections.unmodifiableMap(new LinkedHashMap<>(notes));
    }

    public static ToolOutput of(List<ToolEntity> entities) {
        return new ToolOutput(entities, Map.of());
    }

    public static ToolOutput note(String key, Object value) {
        return new ToolOutput(List.of(), Map.of(key, value));
    }
}
