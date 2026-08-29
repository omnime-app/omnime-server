package com.jaeychoi.omnime.domain.policy;

import java.util.Arrays;

import lombok.RequiredArgsConstructor;

/** 서비스가 관리하는 정책 문서의 종류. URL 경로는 kebab-case로 노출한다. */
@RequiredArgsConstructor
public enum PolicyType {
    TERMS_OF_SERVICE("terms-of-service"),
    PRIVACY_POLICY("privacy-policy");

    private final String path;

    public String path() {
        return path;
    }

    public static PolicyType fromPath(String path) {
        return Arrays.stream(values())
                .filter(type -> type.path.equals(path))
                .findFirst()
                .orElseThrow(() -> new PolicyNotFoundException("Unknown policy type: " + path));
    }
}
