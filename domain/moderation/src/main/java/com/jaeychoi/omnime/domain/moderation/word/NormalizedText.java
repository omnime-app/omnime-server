package com.jaeychoi.omnime.domain.moderation.word;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

/**
 * 금칙어를 견주는 모양. 글자와 숫자만 남기고 소문자로 내린다 — "시.발", "f u c k", "Ｆｕｃｋ"이 모두 같은 말이 된다.
 *
 * <p><b>한글 호환 자모(ㄱ~ㅣ)는 NFKC를 거치지 않는다.</b> NFKC는 "ㅅㅂ"의 호환 자모를 조합용 자모(U+1109…)로 바꾸는데, 그러면 표에
 * 적어 둔 "ㅅㅂ"과 사용자가 친 "ㅅㅂ"이 서로 다른 글자가 된다. 그래서 먼저 전체를 NFC로 묶고(풀어 쓴 한글을 음절로), 그다음 글자마다
 * 호환 자모가 아니면 NFKC를 건다(전각 영문·합자를 보통 글자로).
 *
 * <p><b>띄어쓰기·문장부호로 갈린 조각을 기억한다.</b> 글자만 이어 붙이면 "오후 5시 발표"가 "5시발표"가 되어 "시발"에 걸리고, "한강 간식"이
 * "강간"에 걸린다. 그래서 조각 경계를 넘는 일치는 <b>조각들이 정확히 그 낱말을 이룰 때만</b> 센다 — "시 발", "s.h.i.t", "개.새.끼"는
 * 걸리고 "5시 발표", "this hit"은 걸리지 않는다. 한 조각 안의 일치는 그대로 센다("개시발", "bullshit").
 *
 * <p>표의 낱말과 사용자의 글이 같은 함수를 지나야 한다 — 그래서 저장할 때도 이것으로 정리한 값({@link #value})을 넣는다.
 *
 * @param value 글자·숫자만 이어 붙인 소문자
 * @param pieceStarts 둘째 조각부터 각 조각이 {@code value}에서 시작하는 자리, 오름차순. 비어 있으면 한 조각이다
 */
public record NormalizedText(String value, List<Integer> pieceStarts) {

    private static final char COMPATIBILITY_JAMO_FIRST = '㄰';
    private static final char COMPATIBILITY_JAMO_LAST = '㆏';

    public NormalizedText {
        value = value == null ? "" : value;
        pieceStarts = pieceStarts == null ? List.of() : List.copyOf(pieceStarts);
    }

    /** 이미 정리한 낱말 — 한 조각이다. */
    public NormalizedText(String value) {
        this(value, List.of());
    }

    public static NormalizedText of(String raw) {
        if (raw == null || raw.isEmpty()) {
            return new NormalizedText("");
        }
        String composed = Normalizer.normalize(raw, Normalizer.Form.NFC);
        StringBuilder kept = new StringBuilder(composed.length());
        List<Integer> starts = new ArrayList<>();
        boolean[] broken = {false};
        composed.codePoints().forEach(codePoint -> {
            String piece = isCompatibilityJamo(codePoint)
                    ? Character.toString(codePoint)
                    : Normalizer.normalize(Character.toString(codePoint), Normalizer.Form.NFKC);
            piece.codePoints().forEach(normalized -> {
                if (!Character.isLetterOrDigit(normalized)) {
                    broken[0] = true;
                    return;
                }
                if (broken[0] && !kept.isEmpty()) {
                    starts.add(kept.length());
                }
                broken[0] = false;
                kept.appendCodePoint(Character.toLowerCase(normalized));
            });
        });
        return new NormalizedText(kept.toString(), starts);
    }

    public boolean isEmpty() {
        return value.isEmpty();
    }

    /**
     * 이 글에 {@code word}가 들어 있나. 빈 낱말은 아무것에도 들지 않는다. 한 조각 안에 있거나, 조각 여럿에 걸치면 첫 조각의 처음에서 시작해 끝
     * 조각의 끝에서 끝나야 한다.
     */
    public boolean contains(NormalizedText word) {
        if (word.isEmpty()) {
            return false;
        }
        String target = word.value();
        for (int at = value.indexOf(target); at >= 0; at = value.indexOf(target, at + 1)) {
            int end = at + target.length();
            if (withinOnePiece(at, end) || (startsPiece(at) && endsPiece(end))) {
                return true;
            }
        }
        return false;
    }

    private boolean withinOnePiece(int from, int to) {
        return pieceStarts.stream().noneMatch(start -> start > from && start < to);
    }

    private boolean startsPiece(int at) {
        return at == 0 || pieceStarts.contains(at);
    }

    private boolean endsPiece(int end) {
        return end == value.length() || pieceStarts.contains(end);
    }

    private static boolean isCompatibilityJamo(int codePoint) {
        return codePoint >= COMPATIBILITY_JAMO_FIRST && codePoint <= COMPATIBILITY_JAMO_LAST;
    }
}
