package com.jaeychoi.omnime.domain.user.account;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 사용자 사이에서 유일한 닉네임. 값은 언제나 정규화된 형태로만 존재한다.
 *
 * <p>정규화는 세 가지를 한다.
 *
 * <ul>
 *   <li>NFC 합성 — 한글은 조합형(자모)과 완성형 두 가지로 인코딩될 수 있어, 눈으로 같은 두 닉네임이
 *       바이트로 다를 수 있다. 저장 전에 합쳐 두지 않으면 유일성 검사를 그대로 통과한다.
 *   <li>공백 축약 — 앞뒤 공백을 없애고 중간의 연속 공백을 하나로 줄인다. 보이지 않는 차이로 같은
 *       이름이 둘 존재하는 것을 막는다.
 *   <li>대소문자 접기 — 저장 값은 사용자가 쓴 그대로 두고, 유일성만 {@link #key()}로 판정한다.
 * </ul>
 *
 * <p>유일성의 진짜 보증은 {@code ux_users_nickname} 유니크 인덱스다. 이 타입은 저장되는 값의 모양을
 * 고정할 뿐이고, 동시에 들어온 두 요청은 DB가 걸러낸다.
 */
public record Nickname(String value) {

    /** {@code users.nickname VARCHAR(50)}. Postgres의 길이는 문자 수라 코드 포인트로 센다. */
    private static final int MAX_LENGTH = 50;

    private static final Pattern WHITESPACE_RUN = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    public Nickname {
        value = canonical(value);
    }

    public static Nickname of(String value) {
        return new Nickname(value);
    }

    /**
     * 유일성을 판정하는 키. 마이그레이션의 인덱스 표현식 {@code lower(normalize(nickname, NFC))}과 같은
     * 모양이다. 접기 규칙이 Postgres와 미세하게 어긋나는 문자가 있어도 최종 판정은 인덱스가 하므로
     * 결과는 "빈 이름이라 했는데 저장에서 충돌"로 나올 뿐 중복이 생기지는 않는다.
     */
    public String key() {
        return value.toLowerCase(Locale.ROOT);
    }

    /** 이미 쓰이는 닉네임을 비켜 갈 때 붙이는 숫자 꼬리. 컬럼 길이를 넘지 않도록 앞을 자른다. */
    public Nickname withSuffix(int suffix) {
        String tail = Integer.toString(suffix);
        return new Nickname(truncate(value, MAX_LENGTH - tail.length()) + tail);
    }

    private static String canonical(String value) {
        if (value == null) {
            throw new InvalidNicknameException("Nickname must not be blank");
        }

        String composed = Normalizer.normalize(value, Normalizer.Form.NFC);
        String collapsed = WHITESPACE_RUN.matcher(composed).replaceAll(" ").strip();

        if (collapsed.isEmpty()) {
            throw new InvalidNicknameException("Nickname must not be blank");
        }
        if (collapsed.codePointCount(0, collapsed.length()) > MAX_LENGTH) {
            throw new InvalidNicknameException("Nickname must be at most " + MAX_LENGTH + " characters");
        }
        return collapsed;
    }

    private static String truncate(String value, int maxCodePoints) {
        return value.codePointCount(0, value.length()) <= maxCodePoints
                ? value
                : value.substring(0, value.offsetByCodePoints(0, maxCodePoints));
    }
}
