package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;

/**
 * 도구 입력 칸 하나. {@code refKind}는 {@link ToolParamType#REF}일 때만 있다 — 어느 종류의 참조를 받는가.
 *
 * @param impliedBy 이 참조 칸을 정하는 다른 참조 칸의 이름 — 그 칸이 풀렸으면 이 칸이 풀리지 않아도 막지 않고 뺀다({@link #impliedBy(String)})
 */
public record ToolParam(
        String name,
        ToolParamType type,
        boolean required,
        String description,
        Optional<EntityKind> refKind,
        Optional<String> impliedBy) {
    private static final Pattern NAME = Pattern.compile("[a-z][a-z_]{0,40}");

    public ToolParam {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(description, "description");
        refKind = refKind == null ? Optional.empty() : refKind;
        impliedBy = impliedBy == null ? Optional.empty() : impliedBy;
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("invalid tool param name: " + name);
        }
        if ((type == ToolParamType.REF) != refKind.isPresent()) {
            throw new IllegalArgumentException("a ref param needs its kind, and only a ref param has one: " + name);
        }
        if (impliedBy.isPresent() && (type != ToolParamType.REF || required)) {
            throw new IllegalArgumentException("only an optional ref can be implied by another: " + name);
        }
    }

    public ToolParam(
            String name, ToolParamType type, boolean required, String description, Optional<EntityKind> refKind) {
        this(name, type, required, description, refKind, Optional.empty());
    }

    /**
     * 같은 칸, 다른 참조 칸({@code other})이 이것을 정한다고 밝혀서 — 근무표가 정하는 모임처럼. 그 칸이 풀린 호출에서 이 칸의 참조가 이 대화에 없거나
     * 보이지 않으면 관문이 막지 않고 이 칸만 뺀다. 모델이 지어낸 참조(실측 10-31: 도구가 준 적 없는 {@code team:"t1"})가 이미 정해진 대상을
     * 가로막지 않게 — 빼도 찾는 범위는 그 사람이 볼 수 있는 것 그대로다. 그 칸이 풀리지 않았으면 여느 참조처럼 막는다.
     */
    public ToolParam impliedBy(String other) {
        return new ToolParam(name, type, required, description, refKind, Optional.of(other));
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
