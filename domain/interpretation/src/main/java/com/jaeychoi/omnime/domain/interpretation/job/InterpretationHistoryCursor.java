package com.jaeychoi.omnime.domain.interpretation.job;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

/**
 * AI 요청 기록의 불투명 커서. 잡 id 하나를 감싼다. AI 대화({@code ListAiConversation})도 같은 모양이라 이것을 쓴다 — 둘 다 잡을
 * id 내림차순으로 자른다.
 *
 * <p>{@code (created_at, id)} 튜플이 아니라 id만으로 충분한 이유는 잡 id가 UUIDv7이기 때문이다 — 앞
 * 48비트가 생성 시각이라 값 자체가 시간순이고, 유일하므로 같은 값을 가진 두 행이 없다. 시각 컬럼으로
 * 페이지를 나누면 같은 밀리초에 만들어진 행들이 경계에서 중복되거나 빠질 수 있다.
 *
 * <p>정렬은 DB에 맡긴다. {@link UUID#compareTo}는 부호 있는 long 비교라 UUIDv7의 시간순과 어긋나지만,
 * PostgreSQL의 uuid 비교는 바이트 단위 무부호라 시간순과 같다.
 *
 * <p>클라이언트가 직접 조립하지 못하게 Base64 URL-safe로 감싼다. 커서는 우리가 준 것을 그대로 돌려
 * 받는 값이지 클라이언트가 만드는 값이 아니다.
 */
public record InterpretationHistoryCursor(UUID lastId) {

    public String encode() {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(lastId.toString().getBytes(StandardCharsets.UTF_8));
    }

    public static InterpretationHistoryCursor decode(String cursor) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            return new InterpretationHistoryCursor(UUID.fromString(raw));
        } catch (IllegalArgumentException e) {
            throw new InvalidInterpretationHistoryCursorException(cursor, e);
        }
    }
}
