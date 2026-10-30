package com.jaeychoi.omnime.app.api.config;

/**
 * 알림 문구에 인용하는 이름(일정·장소). <b>사용자가 지은 이름에 조사가 붙으므로</b> 받침에 맞춘다 — 한쪽으로 굳혀 두면 절반은
 * 틀린 말이 된다("치과를", "회식를"). 앱의 대화 줄({@code KoreanParticle})과 같은 규칙이다: 끝의 괄호 덧말("(금)")과 닫는 따옴표는
 * 읽지 않고, 숫자는 한자어로 읽은 소리("영·일·이·삼…")의 받침을, 그 밖의 글자(영문)는 받침 없는 것으로 읽는다.
 */
public record QuotedTitle(String title) {

    /** 영·일·이·삼·사·오·육·칠·팔·구 — 받침이 있으면 참. */
    private static final boolean[] DIGIT_HAS_FINAL = {true, true, false, true, false, false, true, true, true, false};

    /** 한글 음절의 받침 차례에서 ㄹ의 자리. */
    private static final int RIEUL = 8;

    public QuotedTitle {
        title = title == null ? "" : title.strip();
    }

    public boolean isBlank() {
        return title.isEmpty();
    }

    /** 따옴표로 감싸고 을/를을 붙인다 — "‘치과’를", "‘회식’을". */
    public String withObjectParticle() {
        return quoted() + (endsWithFinalConsonant() ? "을" : "를");
    }

    /** 따옴표 없이 을/를을 붙인다 — "마감 캐셔를", "오픈 바리스타를", "주방을". 근무표 물어보기 알림이 쓴다(화면 문서의 문구 그대로). */
    public String unquotedWithObjectParticle() {
        return title + (endsWithFinalConsonant() ? "을" : "를");
    }

    /** 따옴표로 감싸고 이/가를 붙인다 — "‘보고서’가", "‘프로젝트 회의’가", "‘팀 창립일’이". 모임 일정 알림이 쓴다. */
    public String quotedWithSubjectParticle() {
        return quoted() + (endsWithFinalConsonant() ? "이" : "가");
    }

    /** 따옴표 없이 이/가를 붙인다 — "12월 근무표가", "주방 근무표 2월이". 근무표 알림이 쓴다(화면 문서의 문구 그대로). */
    public String withSubjectParticle() {
        return title + (endsWithFinalConsonant() ? "이" : "가");
    }

    /** 따옴표 없이 은/는을 붙인다 — "지훈은", "민지는". Omni 근무표 만들기의 "지훈은 카페팀에 없어요."(기획 7-2절 문구 그대로). */
    public String withTopicParticle() {
        return title + (endsWithFinalConsonant() ? "은" : "는");
    }

    /** 따옴표 없이 예요/이에요를 붙인다 — "민지예요", "지훈이에요". Omni 근무표 만들기의 "어느 민지예요?"(기획 7-2절). */
    public String withPoliteCopula() {
        return title + (endsWithFinalConsonant() ? "이에요" : "예요");
    }

    /** 따옴표로 감싸고 로/으로를 붙인다 — "‘회의실 B’로", "‘강당’으로", "‘2층 휴게실’로". 받침이 없거나 ㄹ이면 "로"다. */
    public String quotedWithDirectionParticle() {
        return quoted() + directionParticle();
    }

    /**
     * 따옴표 없이 로/으로를 붙인다 — 읽은 소리의 끝을 따른다: "오후 5시로", "오후 3시 30분으로", "10월 16일~18일로", "10월 20일로". 받침이
     * 없거나 ㄹ이면 "로"다. 모임 일정의 바뀐 시간·날짜 알림이 쓴다.
     */
    public String withDirectionParticle() {
        return title + directionParticle();
    }

    /** 따옴표로만 감싼다 — 뒤에 받침과 무관한 조사("에", "의", "에서")나 띄어 쓴 말이 온다. */
    public String quoted() {
        return "‘" + title + "’";
    }

    private String directionParticle() {
        return endsWithFinalConsonant() && !endsWithRieul() ? "으로" : "로";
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

    /** 끝소리가 ㄹ인가 — 일·칠·팔, 또는 ㄹ 받침 글자. */
    private boolean endsWithRieul() {
        String spoken = spokenEnding(title);
        if (spoken.isEmpty()) {
            return false;
        }
        char last = spoken.charAt(spoken.length() - 1);
        if (last >= '0' && last <= '9') {
            return last == '1' || last == '7' || last == '8';
        }
        return last >= '가' && last <= '힣' && (last - '가') % 28 == RIEUL;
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
