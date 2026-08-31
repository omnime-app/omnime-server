package com.jaeychoi.omnime.domain.interpretation.ai;

/**
 * 사용자가 다시 보내며 덧붙인 한 줄을 입력 안에서 가려내는 표식.
 *
 * <p><b>그냥 이어붙이면 모델이 교정으로 읽지 않는다.</b> 표식 없이 원문 뒤에 붙이면 입력이 조금 길어진
 * 것일 뿐이라, 같은 오독이 그대로 되풀이된다. 실제로 그랬다 — 보충 설명을 무시하고 처음과 같은 해석이
 * 돌아왔다.
 *
 * <p>표식을 입력 본문에 싣는 이유는 {@code AiRequest}에 필드를 더하지 않기 위해서다. 교정은 입력의
 * 일부이지 별개의 채널이 아니고, 이 값이 기록의 원문에 그대로 남아야 사용자가 자기가 무엇을 보탰는지
 * 되짚을 수 있다.
 *
 * <p>영어인 이유는 지시문과 같다. 지시문이 이 문자열을 그대로 인용하므로 둘은 함께 움직인다.
 */
public final class UserCorrection {

    static final String MARKER = "USER CORRECTION:";

    private UserCorrection() {}

    /** 원문 뒤에 교정을 붙인다. 교정이 없으면 원문 그대로다. */
    public static String appendTo(String original, String correction) {
        if (correction == null || correction.isBlank()) {
            return original;
        }
        String marked = MARKER + " " + correction.strip();
        return original == null || original.isBlank() ? marked : original + "\n\n" + marked;
    }

    /**
     * 저장된 입력에서 교정을 도로 갈라낸다. 교정이 없으면 입력 그대로이고 {@code hint}는 비어 있다.
     *
     * <p>본문에 섞인 채로 모델에 넣으면 그저 입력이 길어진 것이라 교정으로 읽히지 않는다. 갈라내어
     * 지시문의 HINT 란으로 올려야 명령으로 읽는다.
     */
    public static Split split(String text) {
        if (text == null) {
            return new Split(null, null);
        }
        int at = text.lastIndexOf(MARKER);
        if (at < 0) {
            return new Split(text, null);
        }
        String hint = text.substring(at + MARKER.length()).strip();
        String input = text.substring(0, at).strip();
        return new Split(input.isEmpty() ? null : input, hint.isEmpty() ? null : hint);
    }

    /** 모델에 넣을 입력과, 지시문으로 올릴 교정. */
    public record Split(String input, String hint) {}
}
