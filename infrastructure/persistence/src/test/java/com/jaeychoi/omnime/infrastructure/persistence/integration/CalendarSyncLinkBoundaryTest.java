package com.jaeychoi.omnime.infrastructure.persistence.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLink;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkDraft;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 링크 저장소의 <b>인자 경계</b>를 실제 Postgres에 걸어 확인한다 — 빈 묶음, 지울 것이 없는 삭제,
 * 있던 값을 없앤 갱신, 정렬과 유니크 키가 문자열을 어떻게 보는가.
 *
 * <p>겹침·충돌 판정은 {@link CalendarSyncLinkPersistenceTest}가 이미 본다. 여기서 보는 것은 그
 * 판정에 <b>들어가기 전</b>에 문장이 서는가다. 빈 목록으로 만든 {@code IN ()}은 문법 오류라 준비
 * 단계에서 죽고, nullable 컬럼을 다시 비우는 갱신은 파라미터 타입을 정하지 못해 죽는다 — 둘 다
 * 인메모리 구현으로는 드러나지 않는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class CalendarSyncLinkBoundaryTest {

    private static final String APPLE = "apple_local";
    private static final String GOOGLE = "google_calendar";
    private static final Instant NOW = Instant.parse("2026-09-02T00:00:00Z");

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresImage.NAME);

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.locations", MigrationLocations::property);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    private CalendarSyncLinkJpaRepository linkJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private CalendarSyncLinkRepository links;
    private UUID userId;
    private UUID scheduleId;

    @BeforeEach
    void setUp() {
        links = new JpaCalendarSyncLinkRepository(linkJpaRepository, new TransactionTemplate(transactionManager));
        userId = insertUser();
        scheduleId = insertSchedule(userId);
    }

    /** 대조 결과 올릴 것이 없는 동기화. 흔한 경우이므로 문장을 보내지 않고 그대로 끝나야 한다. */
    @Test
    void doesNothingWhenTheSyncCarriesNoLink() {
        assertThatCode(() -> links.upsertAll(List.of())).doesNotThrowAnyException();

        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE)).isEmpty();
    }

    /** 지울 것이 없는 정리. {@code IN ()}은 SQL 문법 오류라 빈 목록은 문장을 보내기 전에 걸러야 한다. */
    @Test
    void deletesNothingWhenTheIdListIsEmpty() {
        links.upsertAll(List.of(link("evt-1", "hash-1")));

        assertThatCode(() -> links.deleteAllByUserIdAndIdIn(userId, List.of())).doesNotThrowAnyException();

        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE)).hasSize(1);
    }

    /** 아직 한 번도 맞춰 보지 않은 제공자는 빈 목록이다. */
    @Test
    void answersAnEmptyListForAProviderThatHasNoLinkYet() {
        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE)).isEmpty();
    }

    /**
     * 유니크 키는 {@code (user_id, provider_key, external_event_id)}다. 제공자가 다르면 외부 일정
     * id가 같아도 다른 링크이고, 조회는 물어본 제공자의 것만 돌려준다 — 제공자마다 id 공간이 따로라
     * 겹치는 문자열이 나올 수 있다.
     */
    @Test
    void keepsTheSameExternalEventApartPerProvider() {
        insertCalendarProvider(GOOGLE);
        links.upsertAll(List.of(link("evt-1", "hash-apple")));
        links.upsertAll(List.of(new CalendarSyncLink(
                UUID.randomUUID(), userId, GOOGLE, null, null, "evt-1", scheduleId, "hash-google", null, NOW)));

        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE))
                .singleElement()
                .extracting(CalendarSyncLink::remoteVersion)
                .isEqualTo("hash-apple");
        assertThat(links.findAllByUserIdAndProviderKey(userId, GOOGLE))
                .singleElement()
                .extracting(CalendarSyncLink::remoteVersion)
                .isEqualTo("hash-google");
    }

    /**
     * 정렬은 외부 일정 id의 문자열 순이다. 숫자로 읽지 않으므로 {@code evt-10}이 {@code evt-2}보다
     * 앞선다 — 앱이 이 순서로 두 목록을 나란히 훑어 대조한다면 그쪽도 같은 문자열 순이어야 한다.
     */
    @Test
    void ordersByExternalEventIdAsTextNotAsNumber() {
        links.upsertAll(List.of(link("evt-2", "hash-2"), link("evt-10", "hash-10")));

        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE))
                .extracting(CalendarSyncLink::externalEventId)
                .containsExactly("evt-10", "evt-2");
    }

    /**
     * 있던 값을 다시 비우는 갱신. 사용자가 일정을 특정 캘린더 밖으로 옮기거나 제공자가 수정 시각을 더는
     * 주지 않으면 이 모양이 된다. 타입을 알 수 없는 NULL을 그대로 보내면 Postgres가 파라미터 타입을
     * 정하지 못해 문장 전체가 거절된다 — upsert가 CAST를 붙여 둔 이유가 여기서 확인된다.
     */
    @Test
    void clearsTheNullableColumnsWhenTheNextSyncNoLongerCarriesThem() {
        links.upsertAll(List.of(new CalendarSyncLink(
                UUID.randomUUID(), userId, APPLE, null, "cal-1", "evt-1", scheduleId, "hash-1", NOW, NOW)));

        links.upsertAll(List.of(link("evt-1", "hash-2")));

        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE))
                .singleElement()
                .extracting(
                        CalendarSyncLink::externalCalendarId,
                        CalendarSyncLink::remoteUpdatedAt,
                        CalendarSyncLink::remoteVersion)
                .containsExactly(null, null, "hash-2");
    }

    /** 계정이 사라지면 그 계정의 대응표도 사라진다. 남아 있으면 같은 id로 만든 다음 계정이 남의 대응을 읽는다. */
    @Test
    void deletesTheLinkAlongWithTheAccount() {
        links.upsertAll(List.of(link("evt-1", "hash-1")));

        entityManager
                .createNativeQuery("DELETE FROM users WHERE id = :id")
                .setParameter("id", userId)
                .executeUpdate();

        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE)).isEmpty();
    }

    /** 외부 일정 id는 대소문자를 구분한다. 제공자가 대소문자로만 다른 id를 쓰면 서로 다른 일정이다. */
    @Test
    void treatsExternalEventIdsThatDifferOnlyInCaseAsTwoLinks() {
        links.upsertAll(List.of(link("evt-1", "hash-lower"), link("EVT-1", "hash-upper")));

        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE))
                .extracting(CalendarSyncLink::externalEventId)
                .containsExactlyInAnyOrder("evt-1", "EVT-1");
    }

    /** 지울 id가 중복으로 들어와도 그 링크 하나만 사라진다. 앱이 같은 id를 두 번 담아 보낼 수 있다. */
    @Test
    void ignoresARepeatedIdInTheDeleteList() {
        links.upsertAll(List.of(link("evt-1", "hash-1"), link("evt-2", "hash-2")));
        UUID first =
                links.findAllByUserIdAndProviderKey(userId, APPLE).getFirst().id();

        links.deleteAllByUserIdAndIdIn(userId, List.of(first, first));

        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE))
                .extracting(CalendarSyncLink::externalEventId)
                .containsExactly("evt-2");
    }

    /**
     * {@code timestamptz}는 마이크로초까지만 적는다. 동기화 시각을 {@link Instant}(나노초)로 넣는
     * 쪽에서 보면 그 아래 자리는 넣은 값과 읽은 값이 다르다.
     */
    @Test
    void dropsSubMicrosecondPrecisionFromTheSyncTimestamps() {
        links.upsertAll(List.of(CalendarSyncLink.of(
                userId,
                APPLE,
                new CalendarSyncLinkDraft(null, null, "evt-1", scheduleId, "hash-1", NOW.plusNanos(499)),
                NOW.plusNanos(499))));

        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE))
                .singleElement()
                .extracting(CalendarSyncLink::remoteUpdatedAt, CalendarSyncLink::lastSyncedAt)
                .containsExactly(NOW, NOW);
    }

    private CalendarSyncLink link(String externalEventId, String remoteVersion) {
        return CalendarSyncLink.of(
                userId,
                APPLE,
                new CalendarSyncLinkDraft(null, null, externalEventId, scheduleId, remoteVersion, null),
                NOW);
    }

    /** 지금 카탈로그에 있는 캘린더 제공자는 애플뿐이라, 제공자를 가르는 테스트는 두 번째 행을 직접 넣는다. */
    private void insertCalendarProvider(String providerKey) {
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO integration_providers (provider_key, display_name, kind, available, sort_order)
                        VALUES (:providerKey, :displayName, 'CALENDAR', TRUE, 11)
                        """)
                .setParameter("providerKey", providerKey)
                .setParameter("displayName", "Google 캘린더")
                .executeUpdate();
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        return id;
    }

    private UUID insertSchedule(UUID ownerId) {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO schedules (id, user_id, title, start_at, timezone, status)
                        VALUES (:id, :userId, :title, :startAt, :timezone, :status)
                        """)
                .setParameter("id", id)
                .setParameter("userId", ownerId)
                .setParameter("title", "회의")
                .setParameter("startAt", NOW)
                .setParameter("timezone", "Asia/Seoul")
                .setParameter("status", "CONFIRMED")
                .executeUpdate();
        return id;
    }
}
