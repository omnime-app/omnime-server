package com.jaeychoi.omnime.infrastructure.persistence.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLink;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkDraft;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 서버가 읽는 캘린더(네이버 예약)의 이음 저장소를 실제 Postgres에서 본다 — 바깥 일정 하나에 이음 하나(유일 제약으로 판정하는
 * upsert, id 지키기), 사람·제공자마다 따로, 정렬·시각 정밀도, 일정·계정·연결이 사라지면 함께 사라지는 것, 그리고 이 저장소가
 * 서버 연결의 이어진 행만 다룬다는 것(기기 짝과 건너뛴 예약은 건드리지 않는다). 옛 표(calendar_sync_links)에 같은 값이
 * 비치는 것도 본다 — A2 동안 되돌릴 수 있어야 한다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class JdbcCalendarEventLinkRepositoryTest {

    private static final String NAVER = "naver_calendar";
    private static final String OTHER_SERVER_CALENDAR = "test_server_calendar";
    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private CalendarSyncLinkRepository links;
    private UUID userId;
    private UUID connectionId;

    @BeforeEach
    void setUp() {
        links = new JdbcCalendarEventLinkRepository(
                new NamedParameterJdbcTemplate(dataSource), new TransactionTemplate(transactionManager));
        userId = insertUser();
        connectionId = insertServerConnection(userId, NAVER);
    }

    @Test
    void storesALinkUnderTheServerConnectionAndMirrorsItIntoTheOldTable() {
        UUID schedule = insertSchedule(userId);
        links.upsertAll(List.of(link(userId, NAVER, "/c/1.ics", "\"e1\"", schedule)));

        assertThat(links.findAllByUserIdAndProviderKey(userId, NAVER))
                .singleElement()
                .satisfies(found -> {
                    assertThat(found.scheduleId()).isEqualTo(schedule);
                    assertThat(found.externalCalendarId()).isEqualTo("/c/");
                    assertThat(found.remoteVersion()).isEqualTo("\"e1\"");
                    assertThat(found.connectionId()).isNull();
                    assertThat(found.remoteUpdatedAt()).isNull();
                });
        assertThat(count(
                        """
                        SELECT count(*) FROM calendar_sync_links o JOIN calendar_event_links l ON l.id = o.id
                         WHERE o.user_id = :id AND o.provider_key = 'naver_calendar' AND o.schedule_id = l.schedule_id
                           AND o.remote_version = l.remote_version
                        """,
                        userId))
                .isEqualTo(1);
    }

    /** 판정은 (연결, 바깥 일정)이 한다. 이미 있는 이음은 id를 지킨다 — 동기화 한 번에 id가 바뀌면 지울 대상을 가리킬 수 없다. */
    @Test
    void updatesTheExistingLinkAndKeepsItsId() {
        UUID schedule = insertSchedule(userId);
        links.upsertAll(List.of(link(userId, NAVER, "/c/1.ics", "\"e1\"", schedule)));
        UUID storedId =
                links.findAllByUserIdAndProviderKey(userId, NAVER).getFirst().id();

        links.upsertAll(List.of(link(userId, NAVER, "/c/1.ics", "\"e2\"", schedule)));

        assertThat(links.findAllByUserIdAndProviderKey(userId, NAVER))
                .singleElement()
                .extracting(CalendarSyncLink::id, CalendarSyncLink::remoteVersion)
                .containsExactly(storedId, "\"e2\"");
    }

    /** 같은 묶음에 같은 바깥 일정이 두 번 들어오면 마지막 값이 남는다. 묶음 전체를 거절하지 않는다. */
    @Test
    void keepsTheLastValueWhenOneBatchCarriesTheSameExternalEventTwice() {
        UUID schedule = insertSchedule(userId);
        links.upsertAll(List.of(
                link(userId, NAVER, "/c/1.ics", "\"e1\"", schedule),
                link(userId, NAVER, "/c/1.ics", "\"e2\"", schedule)));

        assertThat(links.findAllByUserIdAndProviderKey(userId, NAVER))
                .singleElement()
                .extracting(CalendarSyncLink::remoteVersion)
                .isEqualTo("\"e2\"");
    }

    @Test
    void keepsLinksOfDifferentUsersAndProvidersApartEvenForTheSameExternalEvent() {
        UUID otherUserId = insertUser();
        insertServerConnection(otherUserId, NAVER);
        insertProvider(OTHER_SERVER_CALENDAR);
        insertServerConnection(userId, OTHER_SERVER_CALENDAR);

        links.upsertAll(List.of(
                link(userId, NAVER, "/c/1.ics", "\"mine\"", insertSchedule(userId)),
                link(otherUserId, NAVER, "/c/1.ics", "\"theirs\"", insertSchedule(otherUserId)),
                link(userId, OTHER_SERVER_CALENDAR, "/c/1.ics", "\"other\"", insertSchedule(userId))));

        assertThat(links.findAllByUserIdAndProviderKey(userId, NAVER))
                .extracting(CalendarSyncLink::remoteVersion)
                .containsExactly("\"mine\"");
        assertThat(links.findAllByUserIdAndProviderKey(otherUserId, NAVER))
                .extracting(CalendarSyncLink::remoteVersion)
                .containsExactly("\"theirs\"");
        assertThat(links.findAllByUserIdAndProviderKey(userId, OTHER_SERVER_CALENDAR))
                .extracting(CalendarSyncLink::remoteVersion)
                .containsExactly("\"other\"");
    }

    /** 연결을 끊는 도중 돌던 동기화가 올린 것. 끊는 쪽이 이미 치웠으므로 쓰지 않고 지나간다(오류 없이). */
    @Test
    void passesOverLinksWhoseServerConnectionIsGone() {
        UUID stranger = insertUser();

        links.upsertAll(List.of(link(stranger, NAVER, "/c/1.ics", "\"e1\"", insertSchedule(stranger))));

        assertThat(links.findAllByUserIdAndProviderKey(stranger, NAVER)).isEmpty();
    }

    /** 문자열 순이다(옛 표와 같은 DB 정렬 규칙). 숫자로 읽지 않으므로 /c/10이 /c/2보다 앞선다. */
    @Test
    void ordersByExternalEventIdAsTextNotAsNumber() {
        links.upsertAll(List.of(
                link(userId, NAVER, "/c/2.ics", "\"2\"", insertSchedule(userId)),
                link(userId, NAVER, "/c/10.ics", "\"10\"", insertSchedule(userId))));

        assertThat(links.findAllByUserIdAndProviderKey(userId, NAVER))
                .extracting(CalendarSyncLink::externalEventId)
                .containsExactly("/c/10.ics", "/c/2.ics");
    }

    /** 바깥 일정 id는 대소문자를 가린다. 대소문자만 다른 id는 서로 다른 일정이다. */
    @Test
    void treatsExternalEventIdsThatDifferOnlyInCaseAsTwoLinks() {
        links.upsertAll(List.of(
                link(userId, NAVER, "/c/1.ics", "\"lower\"", insertSchedule(userId)),
                link(userId, NAVER, "/C/1.ics", "\"upper\"", insertSchedule(userId))));

        assertThat(links.findAllByUserIdAndProviderKey(userId, NAVER))
                .extracting(CalendarSyncLink::externalEventId)
                .containsExactlyInAnyOrder("/c/1.ics", "/C/1.ics");
    }

    /** 있던 캘린더 주소를 다시 비우는 갱신. 타입을 알 수 없는 NULL이 문장을 거절시키지 않는다. */
    @Test
    void clearsTheCalendarIdWhenTheNextSyncNoLongerCarriesIt() {
        UUID schedule = insertSchedule(userId);
        links.upsertAll(List.of(link(userId, NAVER, "/c/1.ics", "\"e1\"", schedule)));

        links.upsertAll(List.of(CalendarSyncLink.of(
                userId, NAVER, new CalendarSyncLinkDraft(null, null, "/c/1.ics", schedule, "\"e2\"", null), NOW)));

        assertThat(links.findAllByUserIdAndProviderKey(userId, NAVER))
                .singleElement()
                .extracting(CalendarSyncLink::externalCalendarId, CalendarSyncLink::remoteVersion)
                .containsExactly(null, "\"e2\"");
    }

    /** timestamptz는 마이크로초까지만 적는다. */
    @Test
    void dropsSubMicrosecondPrecisionFromTheSyncTime() {
        links.upsertAll(List.of(CalendarSyncLink.of(
                userId,
                NAVER,
                new CalendarSyncLinkDraft(null, "/c/", "/c/1.ics", insertSchedule(userId), "\"e1\"", null),
                NOW.plusNanos(499))));

        assertThat(links.findAllByUserIdAndProviderKey(userId, NAVER))
                .singleElement()
                .extracting(CalendarSyncLink::lastSyncedAt)
                .isEqualTo(NOW);
    }

    /** 남의 이음과 없는 id, 같은 id 두 번은 조용히 지나간다. 빈 목록은 아무것도 하지 않는다. */
    @Test
    void deletesOnlyTheCallersOwnLinksByIdAndIgnoresTheRest() {
        links.upsertAll(List.of(
                link(userId, NAVER, "/c/1.ics", "\"1\"", insertSchedule(userId)),
                link(userId, NAVER, "/c/2.ics", "\"2\"", insertSchedule(userId))));
        UUID first =
                links.findAllByUserIdAndProviderKey(userId, NAVER).getFirst().id();

        links.deleteAllByUserIdAndIdIn(UUID.randomUUID(), List.of(first));
        links.deleteAllByUserIdAndIdIn(userId, List.of());
        links.deleteAllByUserIdAndIdIn(userId, List.of(first, first, UUID.randomUUID()));

        assertThat(links.findAllByUserIdAndProviderKey(userId, NAVER))
                .extracting(CalendarSyncLink::externalEventId)
                .containsExactly("/c/2.ics");
    }

    /** 일정·연결·사람 중 무엇이 사라져도 이음은 함께 사라진다. */
    @Test
    void goesAwayWithTheScheduleTheConnectionOrTheUser() {
        UUID schedule = insertSchedule(userId);
        links.upsertAll(List.of(link(userId, NAVER, "/c/1.ics", "\"1\"", schedule)));
        execute("DELETE FROM schedules WHERE id = :id", schedule);
        assertThat(links.findAllByUserIdAndProviderKey(userId, NAVER)).isEmpty();

        links.upsertAll(List.of(link(userId, NAVER, "/c/2.ics", "\"2\"", insertSchedule(userId))));
        execute("DELETE FROM calendar_connections WHERE id = :id", connectionId);
        assertThat(links.findAllByUserIdAndProviderKey(userId, NAVER)).isEmpty();
    }

    /**
     * 이 저장소는 서버 연결의 이어진 행만 다룬다. 건너뛰었던 예약이 이어지면 그 행이 이어진 행이 되고, 제공자 단위로 지워도
     * 건너뛴 예약과 기기 연동(아이폰)의 짝은 남는다 — 동기화 끄기가 이 포트로 "그 제공자의 이음을 버린다"고 해도 아이폰 짝은
     * 일정 쪽에서 따로 푼다.
     */
    @Test
    void touchesOnlyLinkedRowsOfServerConnections() {
        execute(
                """
                INSERT INTO calendar_event_links (id, connection_id, external_event_id, origin, state, remote_version,
                                                  last_synced_at)
                VALUES (gen_random_uuid(), :id, '/c/skipped.ics', 'IMPORTED', 'SKIPPED', '"s"', now())
                """,
                connectionId);
        UUID device = insertDeviceConnection(userId);
        UUID paired = insertSchedule(userId);
        execute(
                """
                INSERT INTO calendar_event_links (id, connection_id, schedule_id, external_event_id, origin, state,
                                                  last_synced_at)
                VALUES (gen_random_uuid(), :id, '%s', 'EK-1', 'EXPORTED', 'LINKED', now())
                """
                        .formatted(paired),
                device);

        UUID schedule = insertSchedule(userId);
        links.upsertAll(List.of(link(userId, NAVER, "/c/skipped.ics", "\"now-linked\"", schedule)));
        assertThat(links.findAllByUserIdAndProviderKey(userId, NAVER))
                .singleElement()
                .extracting(CalendarSyncLink::scheduleId)
                .isEqualTo(schedule);
        assertThat(links.findAllByUserIdAndProviderKey(userId, "apple_local")).isEmpty();

        links.deleteAllByUserIdAndProviderKey(userId, "apple_local");
        links.deleteAllByUserId(userId);

        assertThat(links.findAllByUserIdAndProviderKey(userId, NAVER)).isEmpty();
        assertThat(count("SELECT count(*) FROM calendar_event_links WHERE connection_id = :id", device))
                .isEqualTo(1);
    }

    private static CalendarSyncLink link(
            UUID owner, String provider, String externalEventId, String remoteVersion, UUID scheduleId) {
        return CalendarSyncLink.of(
                owner,
                provider,
                new CalendarSyncLinkDraft(null, "/c/", externalEventId, scheduleId, remoteVersion, null),
                NOW);
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, 'Asia/Seoul')")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .executeUpdate();
        return id;
    }

    private UUID insertServerConnection(UUID owner, String provider) {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, status,
                                                          account_label, connected_at)
                        VALUES (:id, :owner, :provider, 'SERVER', 'IMPORT_ONLY', 'CONNECTED', 'minji', now())
                        """)
                .setParameter("id", id)
                .setParameter("owner", owner)
                .setParameter("provider", provider)
                .executeUpdate();
        entityManager
                .createNativeQuery(
                        "INSERT INTO calendar_connection_calendars (connection_id, external_calendar_id, name)"
                                + " VALUES (:id, '/c/', '예약')")
                .setParameter("id", id)
                .executeUpdate();
        return id;
    }

    private UUID insertDeviceConnection(UUID owner) {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, connected_at)
                        VALUES (:id, :owner, 'apple_local', 'DEVICE', 'TWO_WAY', now())
                        """)
                .setParameter("id", id)
                .setParameter("owner", owner)
                .executeUpdate();
        return id;
    }

    private void insertProvider(String key) {
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO integration_providers (provider_key, display_name, kind, available, sort_order)
                        VALUES (:key, '시험 캘린더', 'CALENDAR', TRUE, 99)
                        ON CONFLICT (provider_key) DO NOTHING
                        """)
                .setParameter("key", key)
                .executeUpdate();
    }

    private UUID insertSchedule(UUID owner) {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO schedules (id, user_id, title_enc, start_at, timezone, status)
                        VALUES (:id, :owner, '\\x01'::bytea, :startAt, 'Asia/Seoul', 'CONFIRMED')
                        """)
                .setParameter("id", id)
                .setParameter("owner", owner)
                .setParameter("startAt", NOW)
                .executeUpdate();
        return id;
    }

    private void execute(String sql, UUID id) {
        entityManager.createNativeQuery(sql).setParameter("id", id).executeUpdate();
    }

    private long count(String sql, UUID id) {
        return ((Number) entityManager
                        .createNativeQuery(sql)
                        .setParameter("id", id)
                        .getSingleResult())
                .longValue();
    }
}
