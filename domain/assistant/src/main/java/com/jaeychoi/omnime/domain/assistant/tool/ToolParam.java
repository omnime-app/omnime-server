package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;

/**
 * 도구 입력 칸 하나. {@code refKind}는 {@link ToolParamType#REF}일 때만 있다 — 어느 종류의 참조를 받는가.
 *
 * @param narrowsOnly 그 사람이 이미 볼 수 있는 것 안에서 좁히기만 하는 참조 칸이다 — 풀리지 않으면 막지 않고 뺀다({@link #narrowing()})
 */
public record ToolParam(
        String name,
        ToolParamType type,
        boolean required,
        String description,
        Optional<EntityKind> refKind,
        boolean narrowsOnly) {
    private static final Pattern NAME = Pattern.compile("[a-z][a-z_]{0,40}");

    public ToolParam {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(description, "description");
        refKind = refKind == null ? Optional.empty() : refKind;
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("invalid tool param name: " + name);
        }
        if ((type == ToolParamType.REF) != refKind.isPresent()) {
            throw new IllegalArgumentException("a ref param needs its kind, and only a ref param has one: " + name);
        }
        if (narrowsOnly && (type != ToolParamType.REF || required)) {
            throw new IllegalArgumentException("only an optional ref can narrow only: " + name);
        }
    }

    public ToolParam(
            String name, ToolParamType type, boolean required, String description, Optional<EntityKind> refKind) {
        this(name, type, required, description, refKind, false);
    }

    /**
     * 같은 칸, 좁히기만 하는 참조로 — 근무 도구의 모임 칸처럼, 빠져도 도구가 그 사람이 볼 수 있는 것 전부에서 찾는 칸. 이 칸의 참조가 이 대화에 없거나
     * 보이지 않으면 관문이 막지 않고 이 칸만 뺀다. 모델이 지어낸 참조(실측 10-31: 도구가 준 적 없는 {@code team:"t1"})가 찾기를 통째로 막지 않게 —
     * 빼면 찾는 범위가 그 사람이 볼 수 있는 것 그대로라 남의 것에 닿는 길이 생기지 않는다. 대상을 가리키는 칸(지울 일정·바꿀 카드)에는 쓰지 않는다 —
     * 빼면 다른 것을 건드린다.
     */
    public ToolParam narrowing() {
        return new ToolParam(name, type, required, description, refKind, true);
    }

    public static ToolParam text(String name, String description) {
        return new ToolParam(name, ToolParamType.TEXT, true, description, Optional.empty());
    }

    public static ToolParam optionalText(String name, String description) {
        return new ToolParam(name, ToolParamType.TEXT, false, description, Optional.empty());
    }

    public static ToolParam integer(String name, String description) {
        return new ToolParam(name, ToolParamType.INTEGER, true, description, Optional.empty());
    }

    public static ToolParam optionalInteger(String name, String description) {
        return new ToolParam(name, ToolParamType.INTEGER, false, description, Optional.empty());
    }

    public static ToolParam flag(String name, String description) {
        return new ToolParam(name, ToolParamType.BOOLEAN, false, description, Optional.empty());
    }

    public static ToolParam texts(String name, String description) {
        return new ToolParam(name, ToolParamType.TEXT_LIST, false, description, Optional.empty());
    }

    public static ToolParam ref(String name, EntityKind kind, String description) {
        return new ToolParam(name, ToolParamType.REF, true, description, Optional.of(kind));
    }

    /** 둘 중 하나를 받는 도구처럼 빠져도 되는 참조. 있으면 관문이 같은 검사로 푼다. */
    public static ToolParam optionalRef(String name, EntityKind kind, String description) {
        return new ToolParam(name, ToolParamType.REF, false, description, Optional.of(kind));
    }
}
