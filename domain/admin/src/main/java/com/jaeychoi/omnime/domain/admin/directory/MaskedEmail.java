package com.jaeychoi.omnime.domain.admin.directory;

import java.util.Locale;

/**
 * 관리 콘솔에 나갈 이메일을 가린다.
 *
 * <p><b>가리는 일을 서버가 한다.</b> 원문을 내려보내고 화면에서 가리는 방식은 쓰지 않는다 — 네트워크
 * 탭에 원문이 그대로 있고, 그러면 "누가 무엇을 열어 봤는가"를 적어 둔 감사 로그가 아무것도 증명하지
 * 못한다. 열람 기록은 실제로 열람한 것만 기록해야 뜻이 있다.
 *
 * <p>앞 두 글자를 남기는 이유는 <b>CS가 사용자와 통화하며 대조할 최소한</b>이기 때문이다. 그보다
 * 많이 남기면 가린 뜻이 없고, 적게 남기면 같은 도메인 사용자를 구분하지 못해 조회를 반복하게 된다.
 *
 * <p>별표 개수는 원문 길이와 무관하게 넷으로 고정한다. 길이를 그대로 비추면 <b>가린 값에서 원문
 * 길이가 새어 나간다.</b>
 */
public final class MaskedEmail {

    private static final String MASK = "****";
    private static final int KEPT = 2;
    private static final char AT = '@';

    private MaskedEmail() {}

    /**
     * 이메일이 없는 신원도 있다. 애플은 이메일 가리기를 켜면 주지 않고, 제공자에 따라 아예 주지 않는
     * 경우도 있다 — 그때는 가릴 것도 없으므로 빈 값 그대로 둔다.
     */
    public static String of(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        int at = normalized.indexOf(AT);
        // '@'가 없으면 이메일이 아니다. 도메인을 못 가르므로 통째로 가린다 — 형태를 못 믿는 값에서
        // 일부를 남기면 무엇을 남긴 것인지 알 수 없다.
        if (at <= 0) {
            return MASK;
        }
        String local = normalized.substring(0, at);
        String domain = normalized.substring(at);
        return (local.length() <= KEPT ? "" : local.substring(0, KEPT)) + MASK + domain;
    }
}
