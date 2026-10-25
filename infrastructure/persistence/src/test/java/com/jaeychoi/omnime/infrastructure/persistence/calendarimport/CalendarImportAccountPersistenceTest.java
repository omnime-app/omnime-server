package com.jaeychoi.omnime.infrastructure.persistence.calendarimport;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccountRepository;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccountStatus;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarCredentials;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteCalendar;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 가져오기 계정 저장소. 비밀번호가 평문으로 들어가지 않는 것, 동기화 집기가 DB에서 판정되는 것, 맞출 때가
 * 된 계정을 고르는 규칙을 실제 Postgres에서 본다.
 *
 * <p>집기는 트랜잭션 경계가 요점이라 시험 전체를 트랜잭션으로 감싸지 않는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CalendarImportAccountPersistenceTest {

    private static final Instant NOW = Instant.parse("2026-09-19T12:00:00Z");
    private static final String NAVER = "naver_calendar";

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private CalendarConnectionAccountJpaRepository accountJpaRepository;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private CalendarAccountRepository accounts;

    @BeforeEach
    void setUp() {
        accounts = new JpaCalendarConnectionAccountRepository(
                accountJpaRepository,
                new NamedParameterJdbcTemplate(dataSource),
                new TransactionTemplate(transactionManager));
    }

    @Test
    void storesThePasswordEncryptedAndReadsItBack() {
        CalendarAccount saved = accounts.save(account(insertUser()));

        byte[] stored = (byte[]) new TransactionTemplate(transactionManager).execute(status -> entityManager
                .createNativeQuery("SELECT credential_enc FROM calendar_connections WHERE id = :id")
                .setParameter("id", saved.id())
                .getSingleResult());

        assertThat(new String(stored, StandardCharsets.UTF_8))
                .as("컬럼에 평문이 남으면 잠근 뜻이 없다")
                .doesNotContain("app-password");
        assertThat(accounts.findByUserIdAndProviderKey(saved.userId(), NAVER))
                .get()
                .satisfies(found -> {
                    assertThat(found.password()).isEqualTo("app-password");
                    assertThat(found.otherCalendarEventCount()).isEqualTo(7);
                });
    }

    @Test
    void onlyOneSideCanClaimAnAccountUntilItIsReleasedOrExpires() {
        CalendarAccount saved = accounts.save(account(insertUser()));

        assertThat(accounts.tryClaim(saved.id(), NOW, NOW.plusSeconds(300))).isTrue();
        assertThat(accounts.tryClaim(saved.id(), NOW.plusSeconds(10), NOW.plusSeconds(310)))
                .isFalse();
        assertThat(accounts.tryClaim(saved.id(), NOW.plusSeconds(301), NOW.plusSeconds(600)))
                .as("집은 쪽이 죽어도 시각이 지나면 풀린다")
                .isTrue();

        accounts.release(saved.id());

        assertThat(accounts.tryClaim(saved.id(), NOW.plusSeconds(302), NOW.plusSeconds(600)))
                .isTrue();
    }

    @Test
    void savingTheAccountKeepsAnExistingClaim() {
        CalendarAccount saved = accounts.save(account(insertUser()));
        accounts.tryClaim(saved.id(), NOW, NOW.plusSeconds(300));

        accounts.save(saved.reconnectedWith(
                new CalendarCredentials("omnime_user", "new-password"), new RemoteCalendar("/c/", "네이버 예약"), 7, NOW));

        assertThat(accounts.tryClaim(saved.id(), NOW.plusSeconds(10), NOW.plusSeconds(310)))
                .isFalse();
    }

    @Test
    void picksNeverSyncedFirstThenTheOldestAndSkipsAccountsNeedingReconnect() {
        CalendarAccount stale = accounts.save(account(insertUser()));
        accounts.markSynced(stale.id(), NOW.minusSeconds(7200));
        CalendarAccount fresh = accounts.save(account(insertUser()));
        accounts.markSynced(fresh.id(), NOW.minusSeconds(60));
        CalendarAccount never = accounts.save(account(insertUser()));
        CalendarAccount broken = accounts.save(account(insertUser()));
        accounts.markNeedsReconnect(broken.id());

        assertThat(accounts.findDue(NOW.minusSeconds(1800), 10))
                .extracting(CalendarAccount::id)
                .containsExactly(never.id(), stale.id());
    }

    @Test
    void markingSyncedOnlyTouchesTheSyncFields() {
        CalendarAccount saved = accounts.save(account(insertUser()));
        accounts.markNeedsReconnect(saved.id());

        CalendarAccount synced = accounts.markSynced(saved.id(), NOW).orElseThrow();

        assertThat(synced.status()).isEqualTo(CalendarAccountStatus.CONNECTED);
        assertThat(synced.lastSyncedAt()).isEqualTo(NOW);
        assertThat(synced.password()).isEqualTo("app-password");
        accounts.deleteById(saved.id());
        assertThat(accounts.markSynced(saved.id(), NOW)).isEmpty();
    }

    @Test
    void remembersSkippedEventsAndForgetsThemWithTheAccount() {
        CalendarAccount saved = accounts.save(account(insertUser()));

        accounts.replaceSkippedEvents(saved.id(), Map.of("/c/1.ics", "\"e1\"", "/c/2.ics", "\"e2\""));
        accounts.replaceSkippedEvents(saved.id(), Map.of("/c/2.ics", "\"e3\""));

        assertThat(accounts.findSkippedEvents(saved.id())).containsExactly(Map.entry("/c/2.ics", "\"e3\""));
        accounts.deleteById(saved.id());
        assertThat(accounts.findSkippedEvents(saved.id()))
                .as("계정과 함께 사라진다(CASCADE)")
                .isEmpty();
    }

    /**
     * 다시 연결해 캘린더가 바뀌면 캘린더 행이 하나로 갈린다. 옛 표(calendar_import_accounts)에도 같은 계정·같은 봉투·바뀐
     * 캘린더가 비친다 — 1.11.x 서버로 되돌려도 같은 계정을 읽는다.
     */
    @Test
    void reconnectingReplacesTheCalendarAndMirrorsIntoTheOldTable() {
        CalendarAccount saved = accounts.save(account(insertUser()));

        CalendarAccount reconnected = accounts.save(saved.reconnectedWith(
                new CalendarCredentials("omnime_user", "new-password"), new RemoteCalendar("/c2/", "예약 2"), 3, NOW));

        assertThat(reconnected.calendarUrl()).isEqualTo("/c2/");
        assertThat(reconnected.password()).isEqualTo("new-password");
        assertThat(count("SELECT count(*) FROM calendar_connection_calendars WHERE connection_id = :id", saved.id()))
                .isEqualTo(1);
        assertThat(count(
                        """
                        SELECT count(*) FROM calendar_import_accounts a JOIN calendar_connections c ON c.id = a.id
                         WHERE a.id = :id AND a.calendar_url = '/c2/' AND a.calendar_name = '예약 2'
                           AND a.password_enc = c.credential_enc AND a.other_calendar_event_count = 3
                        """,
                        saved.id()))
                .isEqualTo(1);
    }

    /**
     * 끄기 API로 이 제공자를 먼저 끈 적이 있으면 같은 사람·제공자의 기기 연동 행이 있다. 연결하면 그 행을 갈아 끼우고 끄기
     * 세대는 옮긴다 — 사람·제공자마다 연결은 하나다.
     */
    @Test
    void connectingTakesOverADeviceRowAndKeepsItsGeneration() {
        UUID userId = insertUser();
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> entityManager
                .createNativeQuery(
                        """
                        INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, connected_at,
                                                          generation)
                        VALUES (gen_random_uuid(), :id, 'naver_calendar', 'DEVICE', 'TWO_WAY', now(), 2)
                        """)
                .setParameter("id", userId)
                .executeUpdate());

        CalendarAccount saved = accounts.save(account(userId));

        assertThat(count("SELECT count(*) FROM calendar_connections WHERE user_id = :id", userId))
                .isEqualTo(1);
        assertThat(count("SELECT generation FROM calendar_connections WHERE id = :id", saved.id()))
                .isEqualTo(2);
    }

    private long count(String sql, UUID id) {
        return ((Number) new TransactionTemplate(transactionManager).execute(status -> entityManager
                        .createNativeQuery(sql)
                        .setParameter("id", id)
                        .getSingleResult()))
                .longValue();
    }

    private static CalendarAccount account(UUID userId) {
        return CalendarAccount.connect(
                userId,
                NAVER,
                new CalendarCredentials("omnime_user", "app-password"),
                new RemoteCalendar("/calendar/booking/", "네이버 예약"),
                7,
                NOW);
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate());
        return id;
    }
}
