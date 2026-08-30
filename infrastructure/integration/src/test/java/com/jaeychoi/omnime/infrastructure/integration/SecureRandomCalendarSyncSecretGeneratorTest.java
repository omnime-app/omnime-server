package com.jaeychoi.omnime.infrastructure.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * 비밀값에서 나온 서명이 URL 모양의 표시 안에 들어가므로 패딩 없이 URL 안전해야 하고, 계정마다 달라야
 * 한다 — 같은 값이 두 계정에 나가면 서로의 미러를 자기 것으로 읽는다.
 */
class SecureRandomCalendarSyncSecretGeneratorTest {

    private final SecureRandomCalendarSyncSecretGenerator generator =
            new SecureRandomCalendarSyncSecretGenerator(new SecureRandom());

    /** 32바이트를 base64url(패딩 없음)로 적으면 43자다. */
    @Test
    void makesAUrlSafeSecretOf32RandomBytes() {
        assertThat(generator.generate()).hasSize(43).matches("[A-Za-z0-9_-]+");
    }

    @Test
    void makesADifferentSecretEveryTime() {
        assertThat(Stream.generate(generator::generate).limit(50).collect(Collectors.toSet()))
                .hasSize(50);
    }
}
