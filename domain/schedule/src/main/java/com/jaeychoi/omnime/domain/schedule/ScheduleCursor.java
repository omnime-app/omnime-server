package com.jaeychoi.omnime.domain.schedule;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.UUID;

/**
 * 일정 목록 커서 페이징의 불투명 커서. {@code (startAt, id)} 튜플을 인코딩한다.
 *
 * <p>클라이언트가 커서를 직접 조립하지 못하게 Base64 URL-safe로 감싼다. 정렬 기준({@code startAt ASC,
 * id ASC})과 커서의 튜플이 어긋나면 페이지 경계에서 항목이 중복되거나 누락된다.
 */
public record ScheduleCursor(OffsetDateTime startAt, UUID id) {

    private static final String SEPARATOR = "|";

    public String encode() {
        String raw = startAt + SEPARATOR + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static ScheduleCursor decode(String cursor) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            int separatorIndex = raw.lastIndexOf(SEPARATOR);
            if (separatorIndex < 0) {
                throw new InvalidScheduleCursorException(cursor);
            }
            OffsetDateTime startAt = OffsetDateTime.parse(raw.substring(0, separatorIndex));
            UUID id = UUID.fromString(raw.substring(separatorIndex + 1));
            return new ScheduleCursor(startAt, id);
        } catch (IllegalArgumentException | DateTimeParseException e) {
            throw new InvalidScheduleCursorException(cursor, e);
        }
    }
}
