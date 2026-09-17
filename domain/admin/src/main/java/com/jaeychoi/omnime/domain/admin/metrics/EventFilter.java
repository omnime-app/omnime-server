package com.jaeychoi.omnime.domain.admin.metrics;

import java.util.Optional;
import java.util.regex.Pattern;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 이벤트 기반 지표에 거는 선택 필터.
 *
 * <p>{@code appVersion}은 정확히 그 버전, {@code minAppVersion}은 그 이상이다. 비교는 점으로 나뉜 숫자를
 * 자리마다 한다 — 문자열로 비교하면 {@code 1.10}이 {@code 1.9}보다 작다. 앞머리가 숫자가 아닌 버전
 * 문자열을 보낸 이벤트는 최소 버전 조건에서 빠진다.
 *
 * <p>{@code excludeTestUsers}는 {@code users.is_test}로 표시한 내부 계정을 뺀다.
 */
public record EventFilter(Optional<String> appVersion, Optional<String> minAppVersion, boolean excludeTestUsers) {

    private static final Pattern NUMERIC_VERSION = Pattern.compile("\\d{1,6}(\\.\\d{1,6}){0,4}");
    private static final int MAX_VERSION_LENGTH = 32;

    public EventFilter {
        appVersion = normalize(appVersion);
        minAppVersion = normalize(minAppVersion);
        appVersion.ifPresent(version -> {
            if (version.length() > MAX_VERSION_LENGTH) {
                throw new InvalidEventFilterException(
                        "appVersion must not exceed " + MAX_VERSION_LENGTH + " characters");
            }
        });
        minAppVersion.ifPresent(version -> {
            if (!NUMERIC_VERSION.matcher(version).matches()) {
                throw new InvalidEventFilterException("minAppVersion must be dot-separated numbers such as 1.4.0");
            }
        });
    }

    public static EventFilter none() {
        return new EventFilter(Optional.empty(), Optional.empty(), false);
    }

    public static EventFilter of(String appVersion, String minAppVersion, boolean excludeTestUsers) {
        return new EventFilter(Optional.ofNullable(appVersion), Optional.ofNullable(minAppVersion), excludeTestUsers);
    }

    private static Optional<String> normalize(Optional<String> value) {
        return value == null ? Optional.empty() : value.map(String::trim).filter(v -> !v.isEmpty());
    }

    /** 필터 요청이 규칙을 벗어났다. HTTP 400으로 매핑된다. */
    public static class InvalidEventFilterException extends DomainException {

        public InvalidEventFilterException(String message) {
            super(message);
        }
    }
}
