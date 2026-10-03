package com.jaeychoi.omnime.domain.team.invite;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.Optional;

/**
 * 손으로 옮겨 적는 6자리 초대 코드. 헷갈리는 0·O·1·I를 뺀 32글자에서 뽑는다(약 10억 가지).
 *
 * <p>경우의 수가 적어 그냥 해시는 거꾸로 풀 수 있으므로 저장소는 서버 비밀키 HMAC({@link InviteCodeDigest})으로 찾는다.
 */
public record InviteCode(String value) {

    /** 0·O·1·I를 뺀 32글자. */
    static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    public static final int LENGTH = 6;

    private static final SecureRandom RANDOM = new SecureRandom();

    public InviteCode {
        if (value == null || value.length() != LENGTH || !value.chars().allMatch(c -> ALPHABET.indexOf(c) >= 0)) {
            throw new IllegalArgumentException("an invite code is " + LENGTH + " characters of the code alphabet");
        }
    }

    public static InviteCode generate() {
        StringBuilder code = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return new InviteCode(code.toString());
    }

    /** 사람이 적은 코드를 읽는다 — 앞뒤 공백을 떼고 대문자로. 코드 모양이 아니면 비어 있다(없는 코드와 같다). */
    public static Optional<InviteCode> parse(String typed) {
        if (typed == null) {
            return Optional.empty();
        }
        String normalized = typed.strip().toUpperCase(Locale.ROOT);
        if (normalized.length() != LENGTH || !normalized.chars().allMatch(c -> ALPHABET.indexOf(c) >= 0)) {
            return Optional.empty();
        }
        return Optional.of(new InviteCode(normalized));
    }

    @Override
    public String toString() {
        return "InviteCode(…)";
    }
}
