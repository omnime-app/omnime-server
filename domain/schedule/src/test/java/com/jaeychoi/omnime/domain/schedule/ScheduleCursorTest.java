package com.jaeychoi.omnime.domain.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ScheduleCursorTest {

    @Test
    void roundTripsThroughEncodeAndDecode() {
        ScheduleCursor cursor = new ScheduleCursor(OffsetDateTime.parse("2026-09-01T09:00:00Z"), UUID.randomUUID());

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
}
