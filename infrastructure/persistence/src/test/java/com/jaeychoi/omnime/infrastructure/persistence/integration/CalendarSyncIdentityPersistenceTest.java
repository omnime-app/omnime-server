package com.jaeychoi.omnime.infrastructure.persistence.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentity;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentityRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 계정의 캘린더 동기화 비밀값이 <b>한 번 정해지면 바뀌지 않는다</b>는 것을 실제 Postgres에 걸어
 * 확인한다. 바뀌면 그 계정이 이미 기기 캘린더에 남긴 미러가 전부 남의 것으로 보여 다시 미러링되고,
 * 사용자 캘린더에 일정이 두 벌이 된다.
 *
 * <p>테스트가 스스로 트랜잭션을 여는 이유는 첫 발급이 겹치는 경우 때문이다. {@code @DataJpaTest}가
 * 감싸는 트랜잭션 안에 두면 준비한 사용자 행이 다른 커넥션에 보이지 않아 동시 요청을 흉내 낼 수 없다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CalendarSyncIdentityPersistenceTest {

    private static final int CONCURRENT_FIRST_CALLS = 8;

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
    private CalendarSyncIdentityJpaRepository identityJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private TransactionTemplate transactions;
    private CalendarSyncIdentityRepository identities;
    private UUID userId;

    @BeforeEach
    void setUp() {
        transactions = new TransactionTemplate(transactionManager);
        identities = new JpaCalendarSyncIdentityRepository(identityJpaRepository, transactions);
        userId = insertUser();
    }

    /** 앱은 첫 동기화 전에 부른다. 그전에는 아무것도 없다. */
    @Test
    void hasNoSecretBeforeTheFirstCall() {
        assertThat(identities.findByUserId(userId)).isEmpty();
    }

    /**
     * 두 번째 요청이 새 값으로 덮어쓰면, 첫 값으로 서명해 기기 캘린더에 남긴 미러가 전부 남의 것으로
     * 보인다. 그래서 이미 있으면 넣지 않고 저장된 것을 돌려준다.
     */
    @Test
    void keepsTheSecretItStoredFirstAndAnswersWithItAgain() {
        CalendarSyncIdentity created = identities.insertIfAbsent(new CalendarSyncIdentity(userId, "first-secret"));

        CalendarSyncIdentity second = identities.insertIfAbsent(new CalendarSyncIdentity(userId, "second-secret"));

        assertThat(created.secret()).isEqualTo("first-secret");
        assertThat(second.secret()).isEqualTo("first-secret");
        assertThat(identities.findByUserId(userId)).contains(created);
    }

    /**
     * 첫 요청이 한꺼번에 들어오는 경우다. 각자 만든 값으로 넣으러 가지만 계정당 한 행이라는 제약이
     * 하나만 통과시키고, 진 쪽은 자기 값을 버리고 이긴 값을 받아 간다. 여기서 값이 갈리면 기기마다
     * 다른 비밀값으로 서명해 서로의 미러를 남의 것으로 읽는다.
     */
    @Test
    void agreesOnOneSecretWhenTheFirstCallsArriveAtOnce() throws Exception {
        CyclicBarrier startTogether = new CyclicBarrier(CONCURRENT_FIRST_CALLS);
        List<Callable<String>> firstCalls = IntStream.range(0, CONCURRENT_FIRST_CALLS)
                .mapToObj(index -> (Callable<String>) () -> {
                    startTogether.await();
                    return identities
                            .insertIfAbsent(new CalendarSyncIdentity(userId, "secret-" + index))
                            .secret();
                })
                .toList();

        List<String> answered;
        try (ExecutorService devices = Executors.newFixedThreadPool(CONCURRENT_FIRST_CALLS)) {
            answered = devices.invokeAll(firstCalls).stream()
                    .map(CalendarSyncIdentityPersistenceTest::valueOf)
                    .toList();
        }

        assertThat(answered).containsOnly(answered.getFirst());
        assertThat(identities.findByUserId(userId))
                .map(CalendarSyncIdentity::secret)
                .contains(answered.getFirst());
    }

    /** 계정이 사라지면 그 계정의 비밀값이 남을 이유가 없다. 다른 표에 맞춰 FK가 함께 지운다. */
    @Test
    void dropsTheSecretAlongWithTheAccount() {
        identities.insertIfAbsent(new CalendarSyncIdentity(userId, "secret"));

        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("DELETE FROM users WHERE id = :id")
                .setParameter("id", userId)
                .executeUpdate());

        assertThat(identities.findByUserId(userId)).isEmpty();
    }

    private static String valueOf(Future<String> answered) {
        try {
            return answered.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for a concurrent first call", e);
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IllegalStateException("A concurrent first call failed", e);
        }
    }

    /** 다른 테스트와 섞이지 않도록 테스트마다 새 계정을 만든다. 커밋되어야 다른 커넥션이 본다. */
    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate());
        return id;
    }
}
