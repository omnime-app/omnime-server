package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import static com.jaeychoi.omnime.domain.integration.calendar.disconnect.CalendarProviders.APPLE;
import static com.jaeychoi.omnime.domain.integration.calendar.disconnect.CalendarProviders.WEBEX;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLink;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkDraft;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKindMismatchException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;

/**
 * 동기화 끄기가 서버 쪽을 동기화 전으로 되돌리는지 — 지울 것과 짝만 풀 것을 가르고, 그 제공자의 링크를 비우고, 세대를 올리고,
 * 끄기 전에 짝지어져 있던 id를 전부 돌려준다. 무엇이 "짝지어진 이 사용자의 일정"인지의 판정은 저장소가 하므로 SQL 규칙은
 * 영속성 시험({@code JdbcExternalCalendarPairsTest})이 본다.
 */
class DisconnectCalendarSyncTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-27T00:00:00Z");

    private final InMemorySyncedSchedulePairs schedules = new InMemorySyncedSchedulePairs();
    private final InMemoryLinks links = new InMemoryLinks();
    private final InMemoryCalendarSyncStates states = new InMemoryCalendarSyncStates();
    private final DisconnectCalendarSync disconnect = new DisconnectCalendarSync(
            new CalendarProviders(), schedules, links, states, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void deletesImportedCopiesAndListedOldCopiesAndUnpairsTheRest() {
        UUID importedCopy = schedules.add(USER_ID, APPLE, "EK-1", true, false);
        UUID sharedImportedCopy = schedules.add(USER_ID, APPLE, "EK-2", true, true);
        UUID oldCopy = schedules.add(USER_ID, APPLE, "EK-3", false, false);
        UUID exported = schedules.add(USER_ID, APPLE, "EK-4", false, true);

        CalendarSyncDisconnection result = disconnect.disconnect(USER_ID, APPLE, List.of(oldCopy));

        assertThat(schedules.deleted).containsExactlyInAnyOrder(importedCopy, sharedImportedCopy, oldCopy);
        assertThat(schedules.unpaired).containsExactly(exported);
        assertThat(result.deleted()).isEqualTo(3);
        assertThat(result.deletedShared()).isEqualTo(1);
        assertThat(result.unpaired()).isEqualTo(1);
        assertThat(result.pairedScheduleIds())
                .containsExactlyInAnyOrder(importedCopy, sharedImportedCopy, oldCopy, exported);
    }

    /** 세대가 올라야 다른 기기가 멈춘다. 끌 때마다 1씩 오르고 끈 시각은 서버 시각이다. */
    @Test
    void advancesTheGenerationEveryTimeSyncIsTurnedOff() {
        assertThat(disconnect.disconnect(USER_ID, APPLE, List.of()).generation())
                .isEqualTo(1);
        assertThat(disconnect.disconnect(USER_ID, APPLE, List.of()).generation())
                .isEqualTo(2);

        assertThat(states.find(USER_ID, APPLE).orElseThrow().disconnectedAt()).isEqualTo(NOW);
    }

    /** 이 제공자의 대응표만 비운다. 다른 제공자의 링크까지 지우면 그쪽 대조가 모든 일정을 새것으로 본다. */
    @Test
    void removesOnlyThisProvidersLinks() {
        links.stored.add(link(APPLE));
        links.stored.add(link("google_calendar"));

        disconnect.disconnect(USER_ID, APPLE, List.of());

        assertThat(links.stored).extracting(CalendarSyncLink::providerKey).containsExactly("google_calendar");
    }

    @Test
    void rejectsMoreOldCopiesThanOneRequestCarries() {
        List<UUID> tooMany = IntStream.rangeClosed(0, DisconnectCalendarSync.MAX_IMPORTED_SCHEDULE_IDS)
                .mapToObj(i -> UUID.randomUUID())
                .toList();

        assertThatThrownBy(() -> disconnect.disconnect(USER_ID, APPLE, tooMany))
                .isInstanceOf(TooManyImportedSchedulesException.class);
        assertThat(states.find(USER_ID, APPLE)).as("nothing happened").isEmpty();
    }

    @Test
    void rejectsAProviderThatIsNotACalendarAndOneItDoesNotKnow() {
        assertThatThrownBy(() -> disconnect.disconnect(USER_ID, WEBEX, List.of()))
                .isInstanceOf(IntegrationProviderKindMismatchException.class);
        assertThatThrownBy(() -> disconnect.disconnect(USER_ID, "google_calendar", List.of()))
                .isInstanceOf(IntegrationProviderNotFoundException.class);
    }

    /**
     * 네 가지가 한 몸이라는 것은 이 어노테이션 하나가 지킨다. 빠지면 다른 기기가 중간 상태(사본은 지웠는데 세대는 그대로)를 보고
     * 외부 캘린더의 원본을 지운다.
     */
    @Test
    void runsInOneTransaction() throws NoSuchMethodException {
        Method method =
                DisconnectCalendarSync.class.getMethod("disconnect", UUID.class, String.class, Collection.class);

        assertThat(method.getAnnotation(Transactional.class)).isNotNull();
    }

    private static CalendarSyncLink link(String providerKey) {
        return CalendarSyncLink.of(
                USER_ID,
                providerKey,
                new CalendarSyncLinkDraft(null, null, "EK-" + providerKey, UUID.randomUUID(), "v1", null),
                NOW);
    }

    private static final class InMemoryLinks implements CalendarSyncLinkRepository {

        private final List<CalendarSyncLink> stored = new ArrayList<>();

        @Override
        public List<CalendarSyncLink> findAllByUserIdAndProviderKey(UUID userId, String providerKey) {
            return stored.stream()
                    .filter(link ->
                            link.userId().equals(userId) && link.providerKey().equals(providerKey))
                    .toList();
        }

        @Override
        public void upsertAll(Collection<CalendarSyncLink> links) {
            stored.addAll(links);
        }

        @Override
        public void deleteAllByUserIdAndIdIn(UUID userId, Collection<UUID> ids) {
            stored.removeIf(link -> link.userId().equals(userId) && ids.contains(link.id()));
        }

        @Override
        public void deleteAllByUserIdAndProviderKey(UUID userId, String providerKey) {
            stored.removeIf(
                    link -> link.userId().equals(userId) && link.providerKey().equals(providerKey));
        }

        @Override
        public void deleteAllByUserId(UUID userId) {
            stored.removeIf(link -> link.userId().equals(userId));
        }
    }
}
