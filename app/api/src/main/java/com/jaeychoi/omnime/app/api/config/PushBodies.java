package com.jaeychoi.omnime.app.api.config;

/**
 * 푸시 본문은 문장으로 끝낸다 — 마침표를 붙인다. 두 문장짜리 본문("응답이 마감됐어요. 답변이 없어 …")이 있어 한 문장짜리만 마침표를
 * 빼면 같은 모임 알림끼리 모양이 달라진다. 제목에는 붙이지 않는다. 이미 마침표·물음표·느낌표로 끝나면 그대로 둔다.
 */
final class PushBodies {

    private PushBodies() {}

    static String sentence(String body) {
        if (body == null || body.isBlank()) {
            return body;
        }
        String trimmed = body.strip();
        char last = trimmed.charAt(trimmed.length() - 1);
        return last == '.' || last == '?' || last == '!' ? trimmed : trimmed + ".";
    }
}
