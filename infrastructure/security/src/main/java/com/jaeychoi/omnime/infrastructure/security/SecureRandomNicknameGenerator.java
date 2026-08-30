package com.jaeychoi.omnime.infrastructure.security;

import java.security.SecureRandom;

import com.jaeychoi.omnime.domain.user.account.NicknameGenerator;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * {@link SecureRandom}으로 20자리 영숫자 닉네임을 만든다.
 *
 * <p>포맷 요구사항은 없다. 충돌을 막는 유일한 성질은 62^20 크기의 알파벳에서 균등하게 뽑는다는 것뿐이다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class SecureRandomNicknameGenerator implements NicknameGenerator {

    private static final int NICKNAME_LENGTH = 20;
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";

    private final SecureRandom random;

    @Override
    public String generate() {
        StringBuilder nickname = new StringBuilder(NICKNAME_LENGTH);
        for (int i = 0; i < NICKNAME_LENGTH; i++) {
            nickname.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return nickname.toString();
    }
}
