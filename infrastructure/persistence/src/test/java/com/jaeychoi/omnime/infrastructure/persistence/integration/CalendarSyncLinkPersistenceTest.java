package com.jaeychoi.omnime.infrastructure.persistence.integration;

import static org.assertj.core.api.Assertions.assertThat;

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
 * 링크 저장소가 마이그레이션이 만든 스키마와 맞물리는지 실제 Postgres에 걸어 확인한다. 여기서 지키는
 * 것은 세 가지다 — 유니크 키로 판정하는 upsert, OAuth 연결 없이 저장되는 애플 로컬 캘린더, 그리고
 * 사용자·일정이 사라질 때 링크가 함께 사라지는 것.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class CalendarSyncLinkPersistenceTest {

    private static final String APPLE = "apple_local";
    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");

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

    /**
     * 애플 로컬 캘린더에는 OAuth 연결이 없다 — 캘린더를 읽는 주체가 서버가 아니라 기기이고 EventKit
     * 권한은 기기 안에서만 통한다. connection_id를 NOT NULL로 두면 이 제공자를 아예 저장할 수 없다.
     */
    @Test
    void storesALinkForAProviderThatHasNoOAuthConnection() {
        links.upsertAll(List.of(link("evt-1", "hash-1", null)));

        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE))
                .singleElement()
                .extracting(
                        CalendarSyncLink::connectionId,
                        CalendarSyncLink::externalCalendarId,
                        CalendarSyncLink::remoteUpdatedAt,
                        CalendarSyncLink::remoteVersion)
                .containsExactly(null, null, null, "hash-1");
    }

    /**
     * 판정은 {@code (user_id, provider_key, external_event_id)}가 한다. 읽고 나서 넣는 방식이면 같은
     * 계정의 두 기기가 같은 순간에 같은 외부 일정을 올릴 때 둘 다 "없음"을 보고 둘 다 넣는다.
     *
     * <p>id가 그대로인 것도 함께 고정한다. 동기화 한 번에 id가 바뀌면 앱이 들고 있던 값으로는 지울
     * 대상을 가리킬 수 없다.
     */
    @Test
    void updatesTheExistingLinkInsteadOfInsertingASecondOneForTheSameExternalEvent() {
        links.upsertAll(List.of(link("evt-1", "hash-1", null)));
        UUID storedId =
                links.findAllByUserIdAndProviderKey(userId, APPLE).getFirst().id();

        links.upsertAll(List.of(link("evt-1", "hash-2", NOW.plusSeconds(60))));

        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE))
                .singleElement()
                .extracting(CalendarSyncLink::id, CalendarSyncLink::remoteVersion, CalendarSyncLink::remoteUpdatedAt)
                .containsExactly(storedId, "hash-2", NOW.plusSeconds(60));
    }

    /** 같은 요청에 같은 외부 일정이 두 번 들어오면 마지막 값이 남는다. 요청 전체를 거절하지 않는다. */
    @Test
    void keepsTheLastValueWhenOneRequestCarriesTheSameExternalEventTwice() {
        links.upsertAll(List.of(link("evt-1", "hash-1", null), link("evt-1", "hash-2", null)));

        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE))
                .singleElement()
                .extracting(CalendarSyncLink::remoteVersion)
                .isEqualTo("hash-2");
    }

    /** 다른 사용자가 같은 캘린더의 같은 일정을 미러링해도 서로 다른 링크다. */
    @Test
    void keepsLinksOfDifferentUsersApartEvenForTheSameExternalEvent() {
        UUID otherUserId = insertUser();
        links.upsertAll(List.of(link("evt-1", "hash-1", null)));
        links.upsertAll(List.of(new CalendarSyncLink(
                UUID.randomUUID(),
                otherUserId,
                APPLE,
                null,
                null,
                "evt-1",
                insertSchedule(otherUserId),
                "hash-9",
                null,
                NOW)));

        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE)).hasSize(1);
        assertThat(links.findAllByUserIdAndProviderKey(otherUserId, APPLE))
                .singleElement()
                .extracting(CalendarSyncLink::remoteVersion)
                .isEqualTo("hash-9");
    }

    /** 일정이 사라지면 그 일정을 가리키는 링크는 아무것도 가리키지 않는다. */
    @Test
    void deletesTheLinkAlongWithTheScheduleItPointsAt() {
        links.upsertAll(List.of(link("evt-1", "hash-1", null)));

        entityManager
                .createNativeQuery("DELETE FROM schedules WHERE id = :id")
                .setParameter("id", scheduleId)
                .executeUpdate();

        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE)).isEmpty();
    }

    /** 남의 링크와 없는 id는 조용히 지나간다. 정리 호출은 두 번 불려도 같은 결과여야 한다. */
    @Test
    void deletesOnlyTheCallersOwnLinksAndIgnoresIdsThatAreNotThere() {
        links.upsertAll(List.of(link("evt-1", "hash-1", null), link("evt-2", "hash-2", null)));
        List<CalendarSyncLink> stored = links.findAllByUserIdAndProviderKey(userId, APPLE);

        links.deleteAllByUserIdAndIdIn(
                UUID.randomUUID(), List.of(stored.getFirst().id()));
        links.deleteAllByUserIdAndIdIn(userId, List.of(stored.getFirst().id(), UUID.randomUUID()));

        assertThat(links.findAllByUserIdAndProviderKey(userId, APPLE))
                .extracting(CalendarSyncLink::externalEventId)
                .containsExactly("evt-2");
    }

    private CalendarSyncLink link(String externalEventId, String remoteVersion, Instant remoteUpdatedAt) {
        return CalendarSyncLink.of(
                userId,
                APPLE,
                new CalendarSyncLinkDraft(null, null, externalEventId, scheduleId, remoteVersion, remoteUpdatedAt),
                NOW);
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
