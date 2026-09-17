package com.jaeychoi.omnime.domain.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RecordUserActivityTest {

    private static final UUID USER = UUID.fromString("0199a1c2-0000-7000-8000-000000000001");

    private final List<String> writes = new ArrayList<>();
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-09-17T10:00:00Z"));
    private final AtomicBoolean storeAccepts = new AtomicBoolean(true);

    private final RecordUserActivity recordUserActivity = new RecordUserActivity(
            (userId, day) -> {
                writes.add(userId + "@" + day);
                return storeAccepts.get();
            },
            new MovingClock());

    @Test
    @DisplayName("같은 UTC 날짜의 두 번째 요청부터는 저장소에 쓰지 않는다")
    void writesOncePerUserPerUtcDay() {
        recordUserActivity.record(USER);
        recordUserActivity.record(USER);
        recordUserActivity.record(USER);

        assertThat(writes).containsExactly(USER + "@2026-09-17");
    }

    @Test
    @DisplayName("사용자마다 따로 센다")
    void countsEachUserSeparately() {
        UUID other = UUID.fromString("0199a1c2-0000-7000-8000-000000000002");

        recordUserActivity.record(USER);
        recordUserActivity.record(other);

        assertThat(writes).hasSize(2);
    }

    @Test
    @DisplayName("날짜는 서버 시간대가 아니라 UTC로 가른다")
    void splitsDaysAtUtcMidnight() {
        now.set(Instant.parse("2026-09-17T23:59:59Z"));
        recordUserActivity.record(USER);
        now.set(Instant.parse("2026-09-18T00:00:00Z"));
        recordUserActivity.record(USER);

        assertThat(writes).containsExactly(USER + "@2026-09-17", USER + "@2026-09-18");
    }

    @Test
    @DisplayName("저장소가 받지 못했으면 다음 요청에서 다시 쓴다")
    void retriesOnTheNextRequestWhenTheStoreDidNotAccept() {
        storeAccepts.set(false);
        recordUserActivity.record(USER);
        storeAccepts.set(true);
        recordUserActivity.record(USER);
        recordUserActivity.record(USER);

        assertThat(writes).hasSize(2);
    }

    @Test
    @DisplayName("사용자가 없는 요청은 무시한다")
    void ignoresRequestsWithoutAUser() {
        recordUserActivity.record(null);

        assertThat(writes).isEmpty();
    }

    private final class MovingClock extends Clock {

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }
}
