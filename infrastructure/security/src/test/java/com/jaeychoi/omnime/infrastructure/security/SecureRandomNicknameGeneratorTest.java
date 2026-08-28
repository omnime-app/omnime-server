package com.jaeychoi.omnime.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class SecureRandomNicknameGeneratorTest {

    private final SecureRandomNicknameGenerator generator = new SecureRandomNicknameGenerator(new SecureRandom());

    @Test
    void generatesATwentyCharacterAlphanumericNickname() {
        String nickname = generator.generate();

        assertThat(nickname).hasSize(20);
        assertThat(nickname).matches("[A-Za-z0-9]{20}");
    }

    @Test
    void generatesADifferentNicknameEachTime() {
        Set<String> nicknames = new HashSet<>();
        IntStream.range(0, 100).forEach(i -> nicknames.add(generator.generate()));

        assertThat(nicknames).hasSize(100);
    }
}
