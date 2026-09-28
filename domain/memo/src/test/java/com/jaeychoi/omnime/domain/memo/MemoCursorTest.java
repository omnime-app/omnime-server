package com.jaeychoi.omnime.domain.memo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class MemoCursorTest {

    @Test
    void roundTripsTheWrittenTimeAndIdThroughAnOpaqueUrlSafeString() {
        MemoCursor cursor = new MemoCursor(Instant.parse("2026-09-28T03:00:00.123456Z"), UUID.randomUUID());

        String encoded = cursor.encode();

        assertThat(encoded).matches("[A-Za-z0-9_-]+");
        assertThat(MemoCursor.decode(encoded)).isEqualTo(cursor);
    }

    @Test
    void readsABlankCursorAsTheFirstPage() {
        assertThat(MemoCursor.decode(null)).isNull();
        assertThat(MemoCursor.decode(" ")).isNull();
    }

    @Test
    void refusesACursorThatIsNotOurs() {
        String wrongShape =
                Base64.getUrlEncoder().encodeToString("2026-09-28T03:00:00Z".getBytes(StandardCharsets.UTF_8));
        String wrongTime = Base64.getUrlEncoder()
                .encodeToString(("yesterday|" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> MemoCursor.decode("%%%")).isInstanceOf(InvalidMemoCursorException.class);
        assertThatThrownBy(() -> MemoCursor.decode(wrongShape)).isInstanceOf(InvalidMemoCursorException.class);
        assertThatThrownBy(() -> MemoCursor.decode(wrongTime)).isInstanceOf(InvalidMemoCursorException.class);
    }
}
