package com.jaeychoi.omnime.domain.integration.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKindMismatchException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;

/** 링크 유스케이스가 지키는 규칙 — 제공자 종류, 묶음 상한, 그리고 저장이 전체 교체가 아니라는 것. */
class CalendarSyncLinkUseCaseTest {

    private static final String APPLE = "apple_local";
    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryProviders providers = new InMemoryProviders();
    private final InMemoryLinks links = new InMemoryLinks();

    private final ListCalendarSyncLinks list = new ListCalendarSyncLinks(providers, links);
    private final RecordingScheduleChecker schedules = new RecordingScheduleChecker();
    private final UpsertCalendarSyncLinks upsert =
            new UpsertCalendarSyncLinks(providers, links, schedules, Clock.fixed(NOW, ZoneOffset.UTC));
    private final DeleteCalendarSyncLinks delete = new DeleteCalendarSyncLinks(links);

    /**
     * 저장은 부분 갱신이다. 대조가 3개월 창 안에서만 일어나므로 이번 묶음에 없는 링크는 지워진 것이
     * 아니라 창 밖의 것이다. 전체 교체로 두면 그 일정들이 다음 대조에서 다시 미러링된다.
     */
    @Test
    void keepsLinksThatWereNotPartOfThisBatch() {
        upsert.upsert(USER_ID, APPLE, List.of(draft("evt-old", "hash-old")));

        List<CalendarSyncLink> stored = upsert.upsert(USER_ID, APPLE, List.of(draft("evt-new", "hash-new")));

        assertThat(stored).extracting(CalendarSyncLink::externalEventId).containsExactly("evt-new", "evt-old");
    }

    /** 마지막으로 맞춘 시각은 서버가 찍는다. 기기 시각을 받으면 시계가 틀어진 기기가 그것을 민다. */
    @Test
    void stampsTheSyncTimeWithTheServerClock() {
        assertThat(upsert.upsert(USER_ID, APPLE, List.of(draft("evt-1", "hash-1"))))
                .singleElement()
                .extracting(CalendarSyncLink::lastSyncedAt)
                .isEqualTo(NOW);
    }

    /**
     * 메신저 키를 이 자리에 보내면 막는다. 그냥 받으면 조회가 언제나 비어 있어 앱이 "아직 안 맞췄다"로
     * 읽고 모든 일정을 다시 미러링한다.
     */
    @Test
    void rejectsAProviderThatIsNotACalendarOnBothReadAndWrite() {
        assertThatThrownBy(() -> list.list(USER_ID, "webex"))
                .isInstanceOf(IntegrationProviderKindMismatchException.class);
        assertThatThrownBy(() -> upsert.upsert(USER_ID, "webex", List.of(draft("evt-1", "hash-1"))))
                .isInstanceOf(IntegrationProviderKindMismatchException.class);
    }

    /** 없는 키는 오타이거나 서버가 아직 모르는 제공자다. 자리를 틀린 것과 구분해서 던진다. */
    @Test
    void rejectsAProviderThatIsNotInTheCatalog() {
        assertThatThrownBy(() -> list.list(USER_ID, "google_calendar"))
                .isInstanceOf(IntegrationProviderNotFoundException.class);
    }

    /** 요청 하나가 트랜잭션 하나다. 상한은 컨트롤러가 아니라 여기가 판단한다. */
    @Test
    void rejectsABatchLargerThanOneTransactionShouldCarry() {
        List<CalendarSyncLinkDraft> tooMany = IntStream.rangeClosed(0, UpsertCalendarSyncLinks.MAX_LINKS)
                .mapToObj(index -> draft("evt-" + index, "hash-" + index))
                .toList();

        assertThatThrownBy(() -> upsert.upsert(USER_ID, APPLE, tooMany))
                .isInstanceOf(TooManyCalendarSyncLinksException.class);
    }

    /** 삭제 id는 질의 문자열로 오므로 URL 길이에 걸린다. 상한이 올리기보다 낮은 이유가 그것이다. */
    @Test
    void rejectsMoreIdsThanTheQueryStringShouldCarry() {
        List<UUID> tooMany = IntStream.rangeClosed(0, DeleteCalendarSyncLinks.MAX_IDS)
                .mapToObj(index -> UUID.randomUUID())
                .toList();

        assertThatThrownBy(() -> delete.delete(USER_ID, tooMany)).isInstanceOf(TooManyCalendarSyncLinksException.class);
    }

    /** 정리 호출은 두 번 불려도 같은 결과여야 한다. 빈 목록도 실패가 아니다. */
    @Test
    void deletesWhatItCanAndIgnoresTheRest() {
        upsert.upsert(USER_ID, APPLE, List.of(draft("evt-1", "hash-1")));
        UUID linkId = list.list(USER_ID, APPLE).getFirst().id();

        delete.delete(USER_ID, List.of(linkId));
        assertThatCode(() -> delete.delete(USER_ID, List.of(linkId))).doesNotThrowAnyException();
        assertThatCode(() -> delete.delete(USER_ID, List.of())).doesNotThrowAnyException();

        assertThat(list.list(USER_ID, APPLE)).isEmpty();
    }

    private static CalendarSyncLinkDraft draft(String externalEventId, String remoteVersion) {
        return new CalendarSyncLinkDraft(null, null, externalEventId, UUID.randomUUID(), remoteVersion, null);
    }

    private static final class InMemoryProviders implements IntegrationProviderRepository {

        private final Map<String, IntegrationProvider> byKey = new LinkedHashMap<>();

        private InMemoryProviders() {
            byKey.put(
                    "webex",
                    new IntegrationProvider(
                            "webex", IntegrationProviderKind.MESSENGER, "Webex", null, true, null, null, 0));
            byKey.put(
                    APPLE,
                    new IntegrationProvider(
                            APPLE,
                            IntegrationProviderKind.CALENDAR,
                            "Apple 캘린더",
                            URI.create("https://example.com/apple.png"),
                            true,
                            null,
                            null,
                            10));
        }

        @Override
        public List<IntegrationProvider> findAllByKind(IntegrationProviderKind kind) {
            return byKey.values().stream()
                    .filter(provider -> provider.kind() == kind)
                    .toList();
        }

        @Override
        public Optional<IntegrationProvider> findByKey(String key) {
            return Optional.ofNullable(byKey.get(key));
        }
    }

    /** 유니크 키로 판정하는 저장소. 그 판정이 계약의 일부라 대역도 같은 키로 덮어쓴다. */
    private static final class InMemoryLinks implements CalendarSyncLinkRepository {

        private final Map<String, CalendarSyncLink> stored = new LinkedHashMap<>();

        @Override
        public List<CalendarSyncLink> findAllByUserIdAndProviderKey(UUID userId, String providerKey) {
            return stored.values().stream()
                    .filter(link ->
                            link.userId().equals(userId) && link.providerKey().equals(providerKey))
                    .sorted(Comparator.comparing(CalendarSyncLink::externalEventId))
                    .toList();
        }

        @Override
        public void upsertAll(Collection<CalendarSyncLink> incoming) {
            incoming.forEach(link -> stored.put(key(link), link));
        }

        @Override
        public void deleteAllByUserIdAndProviderKey(UUID userId, String providerKey) {
            stored.entrySet()
                    .removeIf(entry -> entry.getValue().userId().equals(userId)
                            && entry.getValue().providerKey().equals(providerKey));
        }

        @Override
        public void deleteAllByUserId(UUID userId) {
            stored.entrySet().removeIf(entry -> entry.getValue().userId().equals(userId));
        }

        @Override
        public void deleteAllByUserIdAndIdIn(UUID userId, Collection<UUID> ids) {
            new ArrayList<>(stored.entrySet())
                    .stream()
                            .filter(entry -> entry.getValue().userId().equals(userId)
                                    && ids.contains(entry.getValue().id()))
                            .forEach(entry -> stored.remove(entry.getKey()));
        }

        private static String key(CalendarSyncLink link) {
            return link.userId() + "|" + link.providerKey() + "|" + link.externalEventId();
        }
    }

    /**
     * 링크가 가리키는 일정이 남의 것이면 요청 전체를 거절한다. 외래 키는 "그 일정이 있는가"만 보고
     * "누구의 것인가"는 보지 않아서, 남의 일정 id를 실은 링크가 그대로 저장됐다 — 그러면 그 일정의
     * 주인이 일정을 지우는 순간 CASCADE가 남의 링크까지 함께 지운다.
     */
    @Test
    void refusesTheWholeBatchWhenAnyLinkPointsAtSomeoneElsesSchedule() {
        schedules.refuse();

        assertThatThrownBy(() -> upsert.upsert(USER_ID, APPLE, List.of(draft("evt-1", "hash-1"))))
                .isInstanceOf(IllegalStateException.class);
        assertThat(links.findAllByUserIdAndProviderKey(USER_ID, APPLE))
                .as("부분 저장은 앱이 다음 대조에서 무엇을 다시 올려야 하는지 알 수 없게 만든다")
                .isEmpty();
    }

    /** 소유권 확인은 {@code app:api}가 두 도메인을 엮어서 한다. 여기서는 불렸는지와 결과만 본다. */
    private static final class RecordingScheduleChecker implements SyncedScheduleChecker {

        private boolean refusing;

        void refuse() {
            refusing = true;
        }

        @Override
        public void requireReadable(UUID userId, Collection<UUID> scheduleIds) {
            if (refusing) {
                throw new IllegalStateException("schedule is not owned by " + userId);
            }
        }
    }
}
