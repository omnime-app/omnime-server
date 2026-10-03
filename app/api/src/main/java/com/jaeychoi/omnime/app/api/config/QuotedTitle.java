package com.jaeychoi.omnime.app.api.config;

/**
 * 알림 문구에 인용하는 이름(일정·모임). <b>사용자가 지은 이름에 조사가 붙으므로</b> 받침에 맞춘다 — 한쪽으로 굳혀 두면 절반은
 * 틀린 말이 된다("치과를", "회식를"). 앱의 대화 줄({@code KoreanParticle})과 같은 규칙이다: 끝의 괄호 덧말("(금)")과 닫는 따옴표는
 * 읽지 않고, 숫자는 한자어로 읽은 소리("영·일·이·삼…")의 받침을, 그 밖의 글자(영문)는 받침 없는 것으로 읽는다.
 */
public record QuotedTitle(String title) {

    /** 영·일·이·삼·사·오·육·칠·팔·구 — 받침이 있으면 참. */
    private static final boolean[] DIGIT_HAS_FINAL = {true, true, false, true, false, false, true, true, true, false};

    public QuotedTitle {
        title = title == null ? "" : title.strip();
    }

    public boolean isBlank() {
        return title.isEmpty();
    }

    /** 따옴표로 감싸고 을/를을 붙인다 — "‘치과’를", "‘회식’을". */
    public String withObjectParticle() {
        return "‘" + title + "’" + (endsWithFinalConsonant() ? "을" : "를");
    }

    /** 홑낫표로 감싸고 이/가를 붙인다 — "「제주 여행 모임」이", "「스터디」가". 모임 알림이 쓴다. */
    public String bracketedWithSubjectParticle() {
        return bracketed() + (endsWithFinalConsonant() ? "이" : "가");
    }

    /** 홑낫표로만 감싼다 — 뒤에 받침과 무관한 조사("에", "의", "에서")나 띄어 쓴 말이 온다. */
    public String bracketed() {
        return "「" + title + "」";
    }

    private boolean endsWithFinalConsonant() {
        String spoken = spokenEnding(title);
        if (spoken.isEmpty()) {
            return false;
        }
        char last = spoken.charAt(spoken.length() - 1);
        if (last >= '0' && last <= '9') {
            return DIGIT_HAS_FINAL[last - '0'];
        }
        if (last < '가' || last > '힣') {
            return false;
        }
        return (last - '가') % 28 != 0;
    }

    private static String spokenEnding(String word) {
        String text = word.strip();
        while (true) {
            if (!text.isEmpty() && "’”'\"".indexOf(text.charAt(text.length() - 1)) >= 0) {
                text = text.substring(0, text.length() - 1).strip();
            } else if (text.endsWith(")") && text.lastIndexOf('(') >= 0) {
                text = text.substring(0, text.lastIndexOf('(')).strip();
            } else {
                return text;
            }
        }
    }
}
