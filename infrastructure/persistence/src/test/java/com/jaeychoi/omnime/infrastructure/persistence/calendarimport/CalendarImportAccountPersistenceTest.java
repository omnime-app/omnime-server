package com.jaeychoi.omnime.infrastructure.persistence.calendarimport;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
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
import com.jaeychoi.omnime.domain.integration.connection.EncryptedSecret;
import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;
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
    private CalendarImportAccountJpaRepository accountJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private CalendarAccountRepository accounts;

    @BeforeEach
    void setUp() {
        accounts = new JpaCalendarAccountRepository(
                accountJpaRepository, new ReversingCipher(), new TransactionTemplate(transactionManager));
    }

    @Test
    void storesThePasswordEncryptedAndReadsItBack() {
        CalendarAccount saved = accounts.save(account(insertUser()));

        byte[] stored = (byte[]) new TransactionTemplate(transactionManager).execute(status -> entityManager
                .createNativeQuery("SELECT password FROM calendar_import_accounts WHERE id = :id")
                .setParameter("id", saved.id())
                .getSingleResult());

        assertThat(new String(stored, StandardCharsets.UTF_8)).isNotEqualTo("app-password");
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

    /** 뒤집기만 하는 대역. 알고리즘은 {@code AesGcmSecretCipherTest}가 보고, 여기서는 암호화를 건너뛰지 않는지만 본다. */
    private static final class ReversingCipher implements SecretCipher {

        @Override
        public EncryptedSecret encrypt(String plaintext) {
            return new EncryptedSecret(
                    new byte[] {1, 2, 3},
                    new StringBuilder(plaintext).reverse().toString().getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public String decrypt(EncryptedSecret secret) {
            return new StringBuilder(new String(secret.ciphertext(), StandardCharsets.UTF_8))
                    .reverse()
                    .toString();
        }
    }
}
