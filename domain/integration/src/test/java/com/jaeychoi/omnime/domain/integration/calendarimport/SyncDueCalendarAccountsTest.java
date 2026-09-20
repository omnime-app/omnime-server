package com.jaeychoi.omnime.domain.integration.calendarimport;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 다시 부르는 간격은 요금제가 정한다. 무료는 뜸하게, 구독은 자주.
 *
 * <p>질의는 가장 짧은 간격으로 후보를 뽑으므로 무료 계정도 후보에는 오른다. 거기서 한 번 더 가르는 것이
 * 이 유스케이스의 몫이다.
 */
class SyncDueCalendarAccountsTest {

    private static final Instant NOW = Instant.parse("2026-09-21T12:00:00Z");
    private static final Duration FREE = Duration.ofHours(1);
    private static final Duration PLUS = Duration.ofMinutes(10);

    private final InMemoryCalendarImport.Accounts accounts = new InMemoryCalendarImport.Accounts();
    private final List<UUID> synced = new ArrayList<>();
    private final Map<UUID, Duration> intervals = new java.util.HashMap<>();

    private final CalendarImportCadence cadence = new CalendarImportCadence() {
        @Override
        public Duration intervalFor(UUID userId) {
            return intervals.getOrDefault(userId, FREE);
        }

        @Override
        public Duration shortestInterval() {
            return PLUS;
        }
    };

    @Test
    void 무료는_한_시간이_지나야_다시_부른다() {
        UUID user = UUID.randomUUID();
        intervals.put(user, FREE);
        store(user, NOW.minus(Duration.ofMinutes(20)));

        assertThat(syncDue()).isZero();
        assertThat(synced).isEmpty();
    }

    @Test
    void 구독은_십_분마다_부른다() {
        UUID user = UUID.randomUUID();
        intervals.put(user, PLUS);
        CalendarAccount account = store(user, NOW.minus(Duration.ofMinutes(20)));

        assertThat(syncDue()).isEqualTo(1);
        assertThat(synced).containsExactly(account.id());
    }

    @Test
    void 무료도_한_시간이_지나면_부른다() {
        UUID user = UUID.randomUUID();
        intervals.put(user, FREE);
        CalendarAccount account = store(user, NOW.minus(Duration.ofMinutes(61)));

        assertThat(syncDue()).isEqualTo(1);
        assertThat(synced).containsExactly(account.id());
    }

    @Test
    void 한_번도_맞추지_않은_계정은_요금제와_관계없이_부른다() {
        UUID user = UUID.randomUUID();
        intervals.put(user, FREE);
        CalendarAccount account = store(user, null);

        assertThat(syncDue()).isEqualTo(1);
        assertThat(synced).containsExactly(account.id());
    }

    private int syncDue() {
        return new SyncDueCalendarAccounts(accounts, stubSync(), cadence, 50, Clock.fixed(NOW, ZoneOffset.UTC))
                .syncDue();
    }

    /** 실제 동기화는 이 시험의 관심이 아니다. 부른 계정만 적고 맞춘 시각을 옮긴다. */
    private SyncCalendarAccount stubSync() {
        return new SyncCalendarAccount(
                accounts,
                null,
                null,
                null,
                Duration.ofMinutes(5),
                Duration.ofMinutes(1),
                Duration.ofDays(30),
                Clock.fixed(NOW, ZoneOffset.UTC)) {
            @Override
            public CalendarAccount sync(CalendarAccount account) {
                synced.add(account.id());
                accounts.markSynced(account.id(), NOW);
                return account;
            }
        };
    }

    private CalendarAccount store(UUID userId, Instant lastSyncedAt) {
        CalendarAccount account = new CalendarAccount(
                UUID.randomUUID(),
                userId,
                "naver_calendar",
                "user@naver.com",
                "app-password",
                "https://caldav.naver.com/calendar/1",
                "예약",
                CalendarAccountStatus.CONNECTED,
                NOW.minus(Duration.ofDays(1)),
                lastSyncedAt,
                null);
        accounts.stored.put(account.id(), account);
        return account;
    }
}
