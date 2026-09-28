package com.jaeychoi.omnime.domain.memo;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.UUID;

/**
 * 메모 목록의 불투명 커서 — 마지막 줄의 {@code (writtenAt, id)}. 공유 목록의 커서({@code SharingCursor})와 같은 꼴이다.
 *
 * <p><b>자리가 아니라 값을 든다.</b> 메모는 고치면 쓴 시각이 바뀌어 맨 위로 올라간다. "몇 번째부터"를 들고 있으면 넘기는
 * 사이에 한 장만 고쳐도 경계가 한 칸씩 밀려 같은 메모가 두 번 나오거나 한 장이 빠진다. 값을 들고 있으면 그 값보다 뒤의 것만
 * 읽으므로 앞에서 무엇이 움직여도 뒤는 그대로다. 커서가 가리키던 메모 자체를 고쳐도 커서는 옛 값을 들고 있어 그대로 이어진다.
 *
 * <p>id만으로는 안 되는 이유는 차례가 만든 순서가 아니라 쓴 시각이기 때문이다. id는 같은 시각의 줄끼리 가르는 데만 쓴다.
 *
 * <p>클라이언트가 조립하지 못하게 Base64 URL-safe로 감싼다.
 */
public record MemoCursor(Instant writtenAt, UUID id) {

    private static final String SEPARATOR = "|";

    public static MemoCursor after(Memo last) {
        return new MemoCursor(last.writtenAt(), last.id());
    }

    public String encode() {
        String raw = writtenAt + SEPARATOR + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** 비어 있으면 처음부터다. */
    public static MemoCursor decode(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\" + SEPARATOR, -1);
            if (parts.length != 2) {
                throw new InvalidMemoCursorException(cursor, null);
            }
            return new MemoCursor(Instant.parse(parts[0]), UUID.fromString(parts[1]));
        } catch (IllegalArgumentException | DateTimeParseException e) {
            throw new InvalidMemoCursorException(cursor, e);
        }
    }
}
