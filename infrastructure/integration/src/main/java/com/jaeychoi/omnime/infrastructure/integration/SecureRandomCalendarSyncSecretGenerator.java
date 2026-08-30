package com.jaeychoi.omnime.infrastructure.integration;

import java.security.SecureRandom;
import java.util.Base64;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncSecretGenerator;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 계정의 캘린더 동기화 비밀값을 {@link SecureRandom}으로 만든다.
 *
 * <p>32바이트를 base64url로 적으면 43자다. 패딩 {@code =}는 뺀다 — 이 값에서 나온 서명이 URL 모양의
 * 표시({@code omnime://event/...}) 안에 그대로 들어간다.
 *
 * <p>사용자 id나 가입 시각에서 유도하지 않는다. 유도하면 그 재료를 아는 쪽이 남의 미러 표시를 위조할
 * 수 있고, 그 순간 서명은 아무것도 지키지 않는다. 32바이트는 이 값이 여는 것이 HMAC 키라는 데서 나온
 * 수다 — SHA-256의 블록보다 짧고 추측 대상이 되기에는 충분히 길다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class SecureRandomCalendarSyncSecretGenerator implements CalendarSyncSecretGenerator {

    private static final int RANDOM_BYTES = 32;

    private final SecureRandom random;

    @Override
    public String generate() {
        byte[] bytes = new byte[RANDOM_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
