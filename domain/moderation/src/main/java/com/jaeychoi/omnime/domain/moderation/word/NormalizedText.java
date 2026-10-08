package com.jaeychoi.omnime.domain.moderation.word;

import java.text.Normalizer;
import java.util.Locale;

/**
 * 금칙어를 견주는 모양. 글자와 숫자만 남기고 소문자로 내린다 — "시.발", "f u c k", "Ｆｕｃｋ"이 모두 같은 말이 된다.
 *
 * <p><b>한글 호환 자모(ㄱ~ㅣ)는 NFKC를 거치지 않는다.</b> NFKC는 "ㅅㅂ"의 호환 자모를 조합용 자모(U+1109…)로 바꾸는데, 그러면 표에
 * 적어 둔 "ㅅㅂ"과 사용자가 친 "ㅅㅂ"이 서로 다른 글자가 된다. 그래서 먼저 전체를 NFC로 묶고(풀어 쓴 한글을 음절로), 그다음 글자마다
 * 호환 자모가 아니면 NFKC를 건다(전각 영문·합자를 보통 글자로).
 *
 * <p>표의 낱말과 사용자의 글이 같은 함수를 지나야 한다 — 그래서 저장할 때도 이것으로 정리한 값을 넣는다.
 */
public record NormalizedText(String value) {

    private static final char COMPATIBILITY_JAMO_FIRST = '㄰';
    private static final char COMPATIBILITY_JAMO_LAST = '㆏';

    public NormalizedText {
        value = value == null ? "" : value;
    }

    public static NormalizedText of(String raw) {
        if (raw == null || raw.isEmpty()) {
            return new NormalizedText("");
        }
        String composed = Normalizer.normalize(raw, Normalizer.Form.NFC);
        StringBuilder kept = new StringBuilder(composed.length());
        composed.codePoints().forEach(codePoint -> {
            String piece = isCompatibilityJamo(codePoint)
                    ? Character.toString(codePoint)
                    : Normalizer.normalize(Character.toString(codePoint), Normalizer.Form.NFKC);
            piece.codePoints().filter(Character::isLetterOrDigit).forEach(kept::appendCodePoint);
        });
        return new NormalizedText(kept.toString().toLowerCase(Locale.ROOT));
    }

    public boolean isEmpty() {
        return value.isEmpty();
    }

    /** 이 글에 {@code word}가 들어 있나. 빈 낱말은 아무것에도 들지 않는다. */
    public boolean contains(NormalizedText word) {
        return !word.isEmpty() && value.contains(word.value());
    }

    private static boolean isCompatibilityJamo(int codePoint) {
        return codePoint >= COMPATIBILITY_JAMO_FIRST && codePoint <= COMPATIBILITY_JAMO_LAST;
    }
}
