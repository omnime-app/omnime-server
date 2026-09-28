package com.jaeychoi.omnime.domain.interpretation.view;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * 보기 답의 "더 보기"에서 이어 읽을 자리 — 이미 내려준 줄 수다. 조건을 다시 적용해 매번 새로 찾으므로 그 사이 일정이 바뀌면 줄이 한두
 * 칸 밀릴 수 있다. 달력처럼 시각 순으로 훑어보는 목록이라 그 정도는 받아들인다.
 */
public record ViewMatchCursor(int offset) {

    public static final ViewMatchCursor FIRST = new ViewMatchCursor(0);

    public static ViewMatchCursor decode(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return FIRST;
        }
        try {
            int offset = Integer.parseInt(new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8));
            if (offset < 0) {
                throw new InvalidViewMatchCursorException(cursor, null);
            }
            return new ViewMatchCursor(offset);
        } catch (IllegalArgumentException e) {
            throw new InvalidViewMatchCursorException(cursor, e);
        }
    }

    public String encode() {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(Integer.toString(offset).getBytes(StandardCharsets.UTF_8));
    }
}
