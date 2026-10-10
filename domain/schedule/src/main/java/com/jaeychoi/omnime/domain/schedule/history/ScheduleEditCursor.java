package com.jaeychoi.omnime.domain.schedule.history;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleCursorException;

/** 수정 기록 페이지의 불투명 커서 — 앞 페이지 마지막 줄의 {@code (at, id)}. 정렬({@code at DESC, id DESC})과 같은 튜플이다. */
public record ScheduleEditCursor(Instant at, UUID id) {

    private static final String SEPARATOR = "|";

    public static ScheduleEditCursor after(ScheduleEditEntry entry) {
        return new ScheduleEditCursor(entry.at(), entry.id());
    }

    public String encode() {
        String raw = at + SEPARATOR + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** @throws InvalidScheduleCursorException 이 서버가 낸 커서가 아니다 */
    public static ScheduleEditCursor decode(String cursor) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\" + SEPARATOR, -1);
            if (parts.length != 2) {
                throw new InvalidScheduleCursorException(cursor);
            }
            return new ScheduleEditCursor(Instant.parse(parts[0]), UUID.fromString(parts[1]));
        } catch (IllegalArgumentException | DateTimeParseException e) {
            throw new InvalidScheduleCursorException(cursor, e);
        }
    }
}
