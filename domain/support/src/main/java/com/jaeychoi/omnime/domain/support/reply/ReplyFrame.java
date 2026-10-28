package com.jaeychoi.omnime.domain.support.reply;

import java.util.Optional;

/**
 * 사용자에게 가는 답의 틀. 인사와 마무리는 언제나 같아서 코드가 씌운다 — 모델은 가운데 세 조각(공감·답·마무리 가운데 말)만 쓴다.
 *
 * <pre>
 * 안녕하세요. Omnime 운영자입니다.        ← 틀
 *
 * {공감}
 *
 * {답}
 *
 * 감사합니다. {가운데 말} Omnime가 될 수 있도록 노력하겠습니다.   ← 틀
 * </pre>
 *
 * <p>조각 사이는 빈 줄 하나다 — 앱 문의·신고함에서 한 덩어리로 붙어 읽기 어려웠다(2026-10-28 사용자).
 *
 * <p>자동 답도 같은 이름·같은 인사다(기획 Q4, 2026-10-28). <b>문의는 답 한 번으로 닫히므로 되묻지 않는다</b> — 조각에 물음표가 있으면
 * 틀을 씌우지 않고 비어 있는 결과를 돌려준다. 부르는 쪽은 기본 말로 갈음한다.
 */
public final class ReplyFrame {

    public static final String HELLO = "안녕하세요. Omnime 운영자입니다.";

    static final String PARAGRAPH = "\n\n";

    static final int MAX_EMPATHY = 300;
    static final int MAX_ANSWER = 1200;
    static final int MAX_CLOSING = 40;

    public Optional<String> wrap(String empathy, String answer, String closing) {
        Optional<String> e = piece(empathy, MAX_EMPATHY);
        Optional<String> a = piece(answer, MAX_ANSWER);
        Optional<String> c = piece(closing, MAX_CLOSING);
        if (e.isEmpty() || a.isEmpty() || c.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(
                String.join(PARAGRAPH, HELLO, e.get(), a.get(), "감사합니다. " + c.get() + " Omnime가 될 수 있도록 노력하겠습니다."));
    }

    /** 비었거나, 길거나, 되묻거나, 틀의 말을 스스로 다시 쓴 조각은 받지 않는다. */
    private static Optional<String> piece(String value, int max) {
        if (value == null) {
            return Optional.empty();
        }
        String stripped = value.strip();
        if (stripped.isEmpty() || stripped.length() > max) {
            return Optional.empty();
        }
        if (stripped.contains("?") || stripped.contains("？")) {
            return Optional.empty();
        }
        if (stripped.contains("안녕하세요") || stripped.contains("노력하겠습니다")) {
            return Optional.empty();
        }
        return Optional.of(stripped);
    }
}
