package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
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

import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentity;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentityRepository;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLink;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncSecretGenerator;
import com.jaeychoi.omnime.domain.integration.calendar.DeleteCalendarSyncLinks;
import com.jaeychoi.omnime.domain.integration.calendar.GetCalendarSyncIdentity;
import com.jaeychoi.omnime.domain.integration.calendar.ListCalendarSyncLinks;
import com.jaeychoi.omnime.domain.integration.calendar.UpsertCalendarSyncLinks;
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

    private final CalendarSyncController controller = new CalendarSyncController(
            new GetCalendarSyncIdentity(identities, new CountingSecrets()),
            new ListCalendarSyncLinks(providers, links),
            new UpsertCalendarSyncLinks(providers, links, Clock.fixed(NOW, ZoneOffset.UTC)),
            new DeleteCalendarSyncLinks(links));

    private final MockMvc mockMvc = mockMvcFor(USER_ID);

    /** 같은 컨트롤러를 다른 토큰으로 부른다. 계정 사이의 격리는 컨트롤러가 주체를 어디서 읽는지에 달렸다. */
    private final MockMvc otherUsersMockMvc = mockMvcFor(OTHER_USER_ID);

    /**
     * 시각을 ISO-8601로 주고받는 것이 이 API의 계약이다. standalone MockMvc는 애플리케이션의 Jackson
     * 설정을 쓰지 않아 그대로 두면 epoch 숫자로 나가므로, 운영과 같은 형태로 맞춰 둔다.
     */
    private MockMvc mockMvcFor(UUID userId) {
        return MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new FixedAccessToken(userId))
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
     * 연결이 없는 제공자(애플 로컬)의 링크가 그대로 오간다. connectionId를 필수로 만들면 이 제공자를
     * 아예 올릴 수 없다.
     */
    @Test
    void storesALinkThatHasNoConnectionAndAnswersWithTheServerStampedSyncTime() throws Exception {
        mockMvc.perform(put("/v1/calendar-sync/links")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(upsertBody("evt-1", "hash-1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].externalEventId").value("evt-1"))
                .andExpect(jsonPath("$[0].remoteVersion").value("hash-1"))
                .andExpect(jsonPath("$[0].connectionId").doesNotExist())
                .andExpect(jsonPath("$[0].lastSyncedAt").value(NOW.toString()));
    }

    /**
     * 두 번째 저장이 같은 외부 일정을 갱신한다. 새 링크가 생기면 같은 일정이 두 번 미러링된 것으로
     * 보인다.
     */
    @Test
    void updatesTheLinkOfAnExternalEventItAlreadyKnows() throws Exception {
        mockMvc.perform(put("/v1/calendar-sync/links")
                .contentType(MediaType.APPLICATION_JSON)
                .content(upsertBody("evt-1", "hash-1")));

        mockMvc.perform(put("/v1/calendar-sync/links")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(upsertBody("evt-1", "hash-2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].remoteVersion").value("hash-2"));
    }

    /**
     * 부분 갱신이다. 대조는 3개월 창 안에서만 일어나므로, 이번에 올리지 않은 링크는 지워진 것이 아니라
     * 창 밖의 것이다. 전체 교체로 두면 그 일정들이 다음에 다시 미러링된다.
     */
    @Test
    void leavesLinksOutsideThisBatchAlone() throws Exception {
        mockMvc.perform(put("/v1/calendar-sync/links")
                .contentType(MediaType.APPLICATION_JSON)
                .content(upsertBody("evt-old", "hash-old")));

        mockMvc.perform(put("/v1/calendar-sync/links")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(upsertBody("evt-new", "hash-new")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void listsOnlyTheLinksOfTheProviderBeingReconciled() throws Exception {
        mockMvc.perform(put("/v1/calendar-sync/links")
                .contentType(MediaType.APPLICATION_JSON)
                .content(upsertBody("evt-1", "hash-1")));

        mockMvc.perform(get("/v1/calendar-sync/links").param("providerKey", "apple_local"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].providerKey").value("apple_local"));
    }

    /** 지우는 것은 링크뿐이다. 삭제를 어디까지 전파할지는 제공자마다 달라 여기서 정하지 않는다. */
    @Test
    void deletesTheLinksTheAppNamesAndAnswersWithoutABody() throws Exception {
        mockMvc.perform(put("/v1/calendar-sync/links")
                .contentType(MediaType.APPLICATION_JSON)
                .content(upsertBody("evt-1", "hash-1")));
        UUID linkId = links.stored.values().iterator().next().id();

        mockMvc.perform(delete("/v1/calendar-sync/links").param("ids", linkId.toString()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/v1/calendar-sync/links").param("providerKey", "apple_local"))
                .andExpect(jsonPath("$").isEmpty());
    }

    /**
     * 메신저 키를 이 엔드포인트에 보내면 400이다. 그냥 빈 목록을 주면 앱은 "아직 안 맞췄다"로 읽고
     * 모든 일정을 다시 미러링한다.
     */
    @Test
    void rejectsAProviderThatIsNotACalendar() throws Exception {
        mockMvc.perform(get("/v1/calendar-sync/links").param("providerKey", "webex"))
                .andExpect(status().isBadRequest());
    }

    /** 없는 키는 오타이거나 서버가 아직 모르는 제공자다. 자리를 틀린 것(400)과 구분한다. */
    @Test
    void answersNotFoundForAProviderThatIsNotInTheCatalog() throws Exception {
        mockMvc.perform(get("/v1/calendar-sync/links").param("providerKey", "google_calendar"))
                .andExpect(status().isNotFound());
    }

    private static String upsertBody(String externalEventId, String remoteVersion) {
        return """
                {"providerKey":"apple_local","links":[{"externalEventId":"%s","scheduleId":"%s","remoteVersion":"%s"}]}
                """
                .formatted(externalEventId, SCHEDULE_ID, remoteVersion);
    }

    private record FixedAccessToken(UUID userId) implements HandlerMethodArgumentResolver {

        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return Jwt.class.equals(parameter.getParameterType());
        }

        @Override
        public Object resolveArgument(
                MethodParameter parameter,
                ModelAndViewContainer container,
                NativeWebRequest request,
                WebDataBinderFactory binderFactory) {
            return Jwt.withTokenValue("access")
                    .header("alg", "HS256")
                    .subject(userId.toString())
                    .issuedAt(NOW)
                    .expiresAt(NOW.plus(Duration.ofMinutes(30)))
                    .build();
        }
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
