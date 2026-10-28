package com.jaeychoi.omnime.domain.support.ops;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 운영 채널(바깥 서비스)에 올리기 전에 가린다. 운영자가 판단하는 데 필요한 만큼만 남긴다 — 사용자는 짧은 별칭으로, 이메일·전화·토큰은
 * 표식으로.
 */
public final class OpsMasking {

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern PHONE =
            Pattern.compile("(?<!\\d)(?:01[016789]|0[2-6][0-9]?|070)[-. ]?\\d{3,4}[-. ]?\\d{4}(?!\\d)");
    private static final Pattern TOKEN = Pattern.compile("(?<![A-Za-z0-9_\\-])[A-Za-z0-9_\\-]{32,}(?![A-Za-z0-9_\\-])");

    private OpsMasking() {}

    /** "u-7f3a2c". 콘솔에서 앞자리로 찾을 수 있을 만큼만. */
    public static String alias(UUID userId) {
        return "u-" + userId.toString().substring(0, 6);
    }

    public static String mask(String text) {
        if (text == null) {
            return "";
        }
        String masked = EMAIL.matcher(text).replaceAll("[이메일]");
        masked = PHONE.matcher(masked).replaceAll("[전화번호]");
        return TOKEN.matcher(masked).replaceAll("[가림]");
    }
}
