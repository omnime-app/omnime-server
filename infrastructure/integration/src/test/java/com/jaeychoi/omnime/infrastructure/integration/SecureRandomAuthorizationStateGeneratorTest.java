package com.jaeychoi.omnime.infrastructure.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/** {@code state}는 URL에 그대로 들어가므로 패딩 없이 URL 안전해야 하고, 흐름마다 달라야 한다. */
class SecureRandomAuthorizationStateGeneratorTest {

    private final SecureRandomAuthorizationStateGenerator generator =
            new SecureRandomAuthorizationStateGenerator(new SecureRandom());

    @Test
    void makesAUrlSafeStateWithoutPadding() {
        String state = generator.generate();

        assertThat(state).hasSize(43).matches("[A-Za-z0-9_-]+");
    }

    @Test
    void makesADifferentStateEveryTime() {
        assertThat(Stream.generate(generator::generate).limit(50).collect(Collectors.toSet()))
                .hasSize(50);
    }
}
