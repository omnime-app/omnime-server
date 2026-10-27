package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentity;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentityRepository;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLink;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkDraft;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncSecretGenerator;
import com.jaeychoi.omnime.domain.integration.calendar.GetCalendarSyncIdentity;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.CalendarSyncState;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.CalendarSyncStateRepository;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.DisconnectCalendarSync;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.GetCalendarSyncState;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.ListSyncedSchedulePairs;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.SyncedSchedulePairs;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jayway.jsonpath.JsonPath;

/**
 * 캘린더 동기화 API의 HTTP 계약. 앱이 이 순서로 부른다 — 식별자를 받고, 목록을 받고, 대조하고,
 * 바뀐 것만 올리고, 미러를 지운 것은 정리한다.
 */
class CalendarSyncControllerTest {

    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID OTHER_USER_ID = UUID.randomUUID();
    private static final UUID SCHEDULE_ID = UUID.randomUUID();

    private final FakeProviders providers = new FakeProviders();
    private final FakeLinks links = new FakeLinks();
    private final FakeIdentities identities = new FakeIdentities();
    private final FakePairs pairs = new FakePairs();
    private final FakeStates states = new FakeStates();

    private final CalendarSyncController controller = new CalendarSyncController(
            new GetCalendarSyncIdentity(identities, new CountingSecrets()),
            new ListSyncedSchedulePairs(providers, pairs),
            new GetCalendarSyncState(providers, states),
            new DisconnectCalendarSync(providers, pairs, links, states, Clock.fixed(NOW, ZoneOffset.UTC)));

    private final MockMvc mockMvc = mockMvcFor(USER_ID);

    /** 같은 컨트롤러를 다른 토큰으로 부른다. 계정 사이의 격리는 컨트롤러가 주체를 어디서 읽는지에 달렸다. */
    private final MockMvc otherUsersMockMvc = mockMvcFor(OTHER_USER_ID);

    /**
     * 시각을 ISO-8601로 주고받는 것이 이 API의 계약이다. standalone MockMvc는 애플리케이션의 Jackson
     * 설정을 쓰지 않아 그대로 두면 epoch 숫자로 나가므로, 운영과 같은 형태로 맞춰 둔다.
     */
    private MockMvc mockMvcFor(UUID userId) {
        return MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new FixedAccessToken(userId, NOW))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    /** 앱이 첫 동기화 전에 부른다. 없으면 이 호출이 만들고, 그다음부터는 같은 값이어야 한다. */
    @Test
    void answersWithTheSameSecretOnEveryCall() throws Exception {
        String first = mockMvc.perform(get("/v1/calendar-sync/identity"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.secret").isString())
                .andExpect(jsonPath("$.calendarLabel").value(matchesPattern("[0-9A-F]{6}")))
                .andExpect(jsonPath("$.previousLabels").isEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();

        mockMvc.perform(get("/v1/calendar-sync/identity"))
                .andExpect(status().isOk())
                .andExpect(content().json(first));
    }

    /**
     * 대상은 언제나 토큰의 주체다. 계정을 가리키는 파라미터가 아예 없다는 것을 여기서 고정한다 —
     * 남의 비밀값 하나면 그 계정이 기기 캘린더에 남긴 미러 표시를 전부 위조할 수 있다.
     */
    @Test
    void neverAnswersWithAnotherAccountsSecretEvenWhenTheRequestNamesOne() throws Exception {
        String mine = secretOf(mockMvc.perform(get("/v1/calendar-sync/identity")));
        String theirs = secretOf(otherUsersMockMvc.perform(get("/v1/calendar-sync/identity")));

        String asked = secretOf(mockMvc.perform(get("/v1/calendar-sync/identity")
                .param("userId", OTHER_USER_ID.toString())
                .param("secret", theirs)));

        assertThat(mine).isNotEqualTo(theirs);
        assertThat(asked).isEqualTo(mine);
    }

    private static String secretOf(ResultActions response) throws Exception {
        return JsonPath.read(
                response.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.secret");
    }

    /**
     * 메신저 키를 이 엔드포인트에 보내면 400이다. 그냥 빈 목록을 주면 앱은 "아직 안 맞췄다"로 읽고
     * 모든 일정을 다시 미러링한다.
     */
    @Test
    void rejectsAProviderThatIsNotACalendar() throws Exception {
        mockMvc.perform(get("/v1/calendar-sync/webex/pairs")).andExpect(status().isBadRequest());
    }

    /** 없는 키는 오타이거나 서버가 아직 모르는 제공자다. 자리를 틀린 것(400)과 구분한다. */
    @Test
    void answersNotFoundForAProviderThatIsNotInTheCatalog() throws Exception {
        mockMvc.perform(get("/v1/calendar-sync/google_calendar/pairs")).andExpect(status().isNotFound());
    }

    /** 끄기 전에 세는 목록의 모양. 장이 더 있으면 마지막 일정 id가 커서로 나가고, 마지막 장의 커서는 null이다. */
    @Test
    void pagesThroughThePairsWithAnOpaqueCursor() throws Exception {
        UUID first = new UUID(0, 1);
        UUID second = new UUID(0, 2);
        pairs.stored.add(new SyncedSchedulePairs.Pair(first, "EK-1", true, false));
        pairs.stored.add(new SyncedSchedulePairs.Pair(second, "EK-2", false, true));

        mockMvc.perform(get("/v1/calendar-sync/apple_local/pairs").param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].scheduleId").value(first.toString()))
                .andExpect(jsonPath("$.items[0].externalEventId").value("EK-1"))
                .andExpect(jsonPath("$.items[0].imported").value(true))
                .andExpect(jsonPath("$.items[0].shared").value(false))
                .andExpect(jsonPath("$.nextCursor").value(first.toString()));

        mockMvc.perform(get("/v1/calendar-sync/apple_local/pairs")
                        .param("cursor", first.toString())
                        .param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].scheduleId").value(second.toString()))
                .andExpect(jsonPath("$.items[0].shared").value(true))
                .andExpect(jsonPath("$.nextCursor").isEmpty());
    }

    @Test
    void rejectsAPairPageLargerThanTheLimitOrACursorItDidNotHandOut() throws Exception {
        mockMvc.perform(get("/v1/calendar-sync/apple_local/pairs").param("limit", "1001"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/v1/calendar-sync/apple_local/pairs").param("cursor", "abc"))
                .andExpect(status().isBadRequest());
    }

    /** 한 번도 끈 적 없으면 세대 0과 null이다. 404로 두면 켜기만 한 기기가 통신 실패와 가르지 못한다. */
    @Test
    void answersGenerationZeroBeforeSyncWasEverTurnedOff() throws Exception {
        mockMvc.perform(get("/v1/calendar-sync/apple_local/state"))
                .andExpect(status().isOk())
                .andExpect(content()
                        .json(
                                """
                        {"generation":0,"disconnectedAt":null}
                        """,
                                true));
    }

    @Test
    void turnsSyncOffAndAnswersWhatItDidAndTheNewGeneration() throws Exception {
        UUID imported = new UUID(0, 1);
        UUID exported = new UUID(0, 2);
        pairs.stored.add(new SyncedSchedulePairs.Pair(imported, "EK-1", true, true));
        pairs.stored.add(new SyncedSchedulePairs.Pair(exported, "EK-2", false, false));
        links.upsertAll(List.of(CalendarSyncLink.of(
                USER_ID,
                "apple_local",
                new CalendarSyncLinkDraft(null, null, "evt-1", SCHEDULE_ID, "hash-1", null),
                NOW)));

        mockMvc.perform(
                        post("/v1/calendar-sync/apple_local/disconnect")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                {"importedScheduleIds":[]}
                                """))
                .andExpect(status().isOk())
                .andExpect(content()
                        .json(
                                """
                        {"deleted":1,"deletedShared":1,"unpaired":1,"generation":1,
                         "pairedScheduleIds":["%s","%s"]}
                        """
                                        .formatted(imported, exported),
                                true));

        assertThat(links.stored).isEmpty();
        mockMvc.perform(get("/v1/calendar-sync/apple_local/state"))
                .andExpect(jsonPath("$.generation").value(1))
                .andExpect(jsonPath("$.disconnectedAt").value(NOW.toString()));
    }

    /** 옛 가져온 사본이 없는 기기는 본문을 비워 보낼 수 있다. 빈 목록으로 읽는다. */
    @Test
    void readsAMissingListAsEmpty() throws Exception {
        mockMvc.perform(post("/v1/calendar-sync/apple_local/disconnect")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generation").value(1));
        mockMvc.perform(post("/v1/calendar-sync/apple_local/disconnect"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generation").value(2));
    }

    @Test
    void rejectsAMalformedIdOrMoreIdsThanOneRequestCarries() throws Exception {
        mockMvc.perform(
                        post("/v1/calendar-sync/apple_local/disconnect")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                {"importedScheduleIds":["not-a-uuid"]}
                                """))
                .andExpect(status().isBadRequest());

        String tooMany = IntStream.rangeClosed(0, DisconnectCalendarSync.MAX_IMPORTED_SCHEDULE_IDS)
                .mapToObj(i -> "\"" + UUID.randomUUID() + "\"")
                .collect(Collectors.joining(",", "{\"importedScheduleIds\":[", "]}"));
        mockMvc.perform(post("/v1/calendar-sync/apple_local/disconnect")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tooMany))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/v1/calendar-sync/apple_local/state"))
                .andExpect(jsonPath("$.generation").value(0));
    }

    @Test
    void rejectsTurningOffAProviderThatIsNotACalendar() throws Exception {
        mockMvc.perform(post("/v1/calendar-sync/webex/disconnect")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/v1/calendar-sync/google_calendar/state")).andExpect(status().isNotFound());
    }

    private static final class FakeProviders implements IntegrationProviderRepository {

        private final Map<String, IntegrationProvider> byKey = new LinkedHashMap<>();

        private FakeProviders() {
            byKey.put(
                    "webex",
                    new IntegrationProvider(
                            "webex", IntegrationProviderKind.MESSENGER, "Webex", null, true, null, null, 0));
            byKey.put(
                    "apple_local",
                    new IntegrationProvider(
                            "apple_local", IntegrationProviderKind.CALENDAR, "Apple 캘린더", null, true, null, null, 10));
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

    /** 짝 대역. 이 계정의 애플 짝만 들고 id 순으로 준다. 정리는 가져온 사본을 지우고 나머지는 짝을 푼다. */
    private static final class FakePairs implements SyncedSchedulePairs {

        private final List<Pair> stored = new ArrayList<>();

        @Override
        public Release release(UUID userId, String providerKey, Collection<UUID> importedScheduleIds) {
            List<Pair> paired = page(userId, providerKey, Optional.empty(), Integer.MAX_VALUE);
            List<Pair> doomed = paired.stream()
                    .filter(pair -> pair.imported() || importedScheduleIds.contains(pair.scheduleId()))
                    .toList();
            stored.clear();
            return new Release(
                    doomed.size(),
                    (int) doomed.stream().filter(Pair::shared).count(),
                    paired.size() - doomed.size(),
                    paired.stream().map(Pair::scheduleId).toList());
        }

        @Override
        public List<Pair> page(UUID userId, String providerKey, Optional<UUID> after, int limit) {
            return stored.stream()
                    .sorted(Comparator.comparing(Pair::scheduleId))
                    .filter(pair ->
                            after.map(id -> pair.scheduleId().compareTo(id) > 0).orElse(true))
                    .limit(limit)
                    .toList();
        }
    }

    private static final class FakeStates implements CalendarSyncStateRepository {

        private final Map<String, CalendarSyncState> stored = new LinkedHashMap<>();

        @Override
        public Optional<CalendarSyncState> find(UUID userId, String providerKey) {
            return Optional.ofNullable(stored.get(userId + "|" + providerKey));
        }

        @Override
        public CalendarSyncState advance(UUID userId, String providerKey, Instant disconnectedAt) {
            long generation =
                    find(userId, providerKey).map(CalendarSyncState::generation).orElse(0L) + 1;
            CalendarSyncState advanced = new CalendarSyncState(userId, providerKey, generation, disconnectedAt);
            stored.put(userId + "|" + providerKey, advanced);
            return advanced;
        }
    }

    private static final class CountingSecrets implements CalendarSyncSecretGenerator {

        private int generated;

        @Override
        public String generate() {
            return "secret-" + ++generated;
        }
    }

    /** 계정당 한 행이라는 제약이 판정한다. 대역도 같은 규칙으로 이미 있는 값을 지키고 돌려준다. */
    private static final class FakeIdentities implements CalendarSyncIdentityRepository {

        private final Map<UUID, CalendarSyncIdentity> stored = new LinkedHashMap<>();

        @Override
        public Optional<CalendarSyncIdentity> findByUserId(UUID userId) {
            return Optional.ofNullable(stored.get(userId));
        }

        @Override
        public CalendarSyncIdentity insertIfAbsent(CalendarSyncIdentity identity) {
            return stored.putIfAbsent(identity.userId(), identity) == null ? identity : stored.get(identity.userId());
        }

        @Override
        public void deleteByUserId(UUID userId) {
            stored.remove(userId);
        }
    }

    /** 유니크 키로 판정하는 저장소. 그 판정이 계약의 일부라 대역도 같은 키로 덮어쓴다. */
    private static final class FakeLinks implements CalendarSyncLinkRepository {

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
        public void upsertAll(Collection<CalendarSyncLink> incoming) {
            incoming.forEach(link -> stored.merge(
                    key(link),
                    link,
                    (existing, fresh) -> new CalendarSyncLink(
                            existing.id(),
                            fresh.userId(),
                            fresh.providerKey(),
                            fresh.connectionId(),
                            fresh.externalCalendarId(),
                            fresh.externalEventId(),
                            fresh.scheduleId(),
                            fresh.remoteVersion(),
                            fresh.remoteUpdatedAt(),
                            fresh.lastSyncedAt())));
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
}
