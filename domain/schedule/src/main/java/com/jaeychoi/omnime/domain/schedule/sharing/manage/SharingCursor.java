package com.jaeychoi.omnime.domain.schedule.sharing.manage;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleCursorException;

/** 공유 목록의 커서 — 마지막 줄의 {@code (startAt, id)}. 클라이언트가 조립하지 못하게 Base64로 감싼다. */
public record SharingCursor(OffsetDateTime startAt, UUID id) {

    private static final String SEPARATOR = "|";

    public String encode() {
        String raw = startAt + SEPARATOR + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** 비어 있으면 처음부터다. */
    public static SharingCursor decode(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\" + SEPARATOR, -1);
            if (parts.length != 2) {
                throw new InvalidScheduleCursorException(cursor);
            }
            return new SharingCursor(OffsetDateTime.parse(parts[0]), UUID.fromString(parts[1]));
        } catch (IllegalArgumentException | DateTimeParseException e) {
            throw new InvalidScheduleCursorException(cursor, e);
        }
    }
}
