package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;

/** 도구 입력 칸 하나. {@code refKind}는 {@link ToolParamType#REF}일 때만 있다 — 어느 종류의 참조를 받는가. */
public record ToolParam(
        String name, ToolParamType type, boolean required, String description, Optional<EntityKind> refKind) {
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
