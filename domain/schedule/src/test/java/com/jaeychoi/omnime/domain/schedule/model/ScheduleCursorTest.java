package com.jaeychoi.omnime.domain.schedule.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleCursorException;

class ScheduleCursorTest {

    @Test
    void roundTripsThroughEncodeAndDecode() {
        ScheduleCursor cursor = new ScheduleCursor(
                OffsetDateTime.parse("2026-09-01T00:00:00Z"),
                OffsetDateTime.parse("2026-09-01T09:00:00Z"),
                UUID.randomUUID());

        ScheduleCursor decoded = ScheduleCursor.decode(cursor.encode());

        assertEquals(cursor, decoded);
    }

    @Test
    void rejectsNonBase64Cursors() {
        assertThrows(InvalidScheduleCursorException.class, () -> ScheduleCursor.decode("not base64!!"));
    }

    @Test
    void rejectsBase64CursorsWithTheWrongShape() {
        String malformed = Base64.getUrlEncoder().withoutPadding().encodeToString("no-separator-here".getBytes());

        assertThrows(InvalidScheduleCursorException.class, () -> ScheduleCursor.decode(malformed));
    }

    /** 예전 2-필드({@code startAt|id}) 커서다. anchor 필드가 추가되며 형식이 바뀌었으므로 거부해야 한다. */
    @Test
    void rejectsLegacyTwoFieldCursors() {
        String legacy = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(("2026-09-01T09:00:00Z|" + UUID.randomUUID()).getBytes());

        assertThrows(InvalidScheduleCursorException.class, () -> ScheduleCursor.decode(legacy));
    }
}
