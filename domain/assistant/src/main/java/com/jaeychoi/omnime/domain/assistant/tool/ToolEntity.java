package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;

/**
 * 도구 결과에 담는 것 하나(일정 하나, 멤버 한 명).
 *
 * <p>id는 모델에게 가지 않는다. 관문이 "볼 수 있나"를 다시 확인하고 참조로 바꿔 내보낸다. 못 보는 것이면 결과에서 뺀다.
 * {@code fields}에는 앱이 그 사람에게 보여 주는 칸만 담는다. 값은 글자·수·참·거짓이거나 그 목록이다.
 */
public record ToolEntity(EntityKind kind, UUID id, Map<String, Object> fields) {
    public ToolEntity {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(id, "id");
        fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
    }
}
