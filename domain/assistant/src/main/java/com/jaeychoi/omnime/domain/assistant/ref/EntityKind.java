package com.jaeychoi.omnime.domain.assistant.ref;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 도구가 다루는 것의 종류 — 일정, 모임, 메모, 그리고 앞으로 더할 무엇이든.
 *
 * <p>enum이 아닌 이유: 일정 밖의 기능을 붙일 때 이 모듈을 고치지 않고 종류를 더하게 하려고. 종류마다 "누가 볼 수
 * 있나"를 {@link EntityVisibility}에 같이 등록해야 하고, 등록하지 않은 종류는 아무에게도 보이지 않는다.
 *
 * @param name 소문자 이름(모델에게 보이는 {@code kind})
 * @param refPrefix 참조 앞 글자. {@code s} → {@code s1}, {@code s2}
 */
public record EntityKind(String name, String refPrefix) {
    private static final Pattern NAME = Pattern.compile("[a-z][a-z_]{1,30}");
    private static final Pattern PREFIX = Pattern.compile("[a-z]{1,3}");

    public EntityKind {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(refPrefix, "refPrefix");
        if (!NAME.matcher(name).matches() || !PREFIX.matcher(refPrefix).matches()) {
            throw new IllegalArgumentException("invalid entity kind: " + name + "/" + refPrefix);
        }
    }
}
