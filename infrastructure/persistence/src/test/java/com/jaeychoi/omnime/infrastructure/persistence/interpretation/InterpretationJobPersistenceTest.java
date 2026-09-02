package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 잡 저장소가 마이그레이션이 만든 스키마와 맞물리는지 실제 Postgres에 걸어 확인한다. 특히 선점 —
 * 워커를 여러 대로 늘려도 되는지가 이 UPDATE 한 문장의 원자성에 달려 있고, 인메모리 페이크로는
 * 증명되지 않는다.
 *
 * <p>테스트 트랜잭션을 쓰지 않는다({@code NOT_SUPPORTED}). 워커 경로에도 감싸는 트랜잭션이 없고,
 * 조건부 UPDATE가 각각 자기 트랜잭션에서 커밋되어야 동시성이 실제와 같게 재현된다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class InterpretationJobPersistenceTest {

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
    private InterpretationJobJpaRepository jobJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private InterpretationJobRepository jobs;
    private TransactionTemplate transactions;
    private UUID userId;

    @BeforeEach
    void setUp() {
        jobs = new JpaInterpretationJobRepository(jobJpaRepository);
        transactions = new TransactionTemplate(transactionManager);
        userId = insertUser();
        // 롤백이 없어(NOT_SUPPORTED) 테이블이 테스트 사이에 남는다. 스윕 질의는 "전부"를 보므로
        // 앞 테스트가 남긴 잡이 섞이면 무엇을 골랐는지 정확히 확인할 수 없다.
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("DELETE FROM interpretation_jobs")
                .executeUpdate());
    }

    @Test
    void roundTripsAJobWithItsObjectKeys() {
        InterpretationJob saved = jobs.save(InterpretationJob.userSubmitted(
                userId, InterpretationEntryPoint.DIRECT, null, List.of("me/a.png", "me/b.jpg"), NOW));

        InterpretationJob found = jobs.findById(saved.id()).orElseThrow();
        assertThat(found.inputSource()).isEqualTo("image");
        assertThat(found.inputObjectKeys()).containsExactly("me/a.png", "me/b.jpg");
        assertThat(found.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(found.createdAt()).isEqualTo(NOW);
    }

    /** 다른 사용자의 잡은 존재하지 않는 것과 같다. */
    @Test
    void hidesAJobThatBelongsToSomeoneElse() {
        InterpretationJob saved = jobs.save(
                InterpretationJob.userSubmitted(userId, InterpretationEntryPoint.DIRECT, "내일 3시에 회의", List.of(), NOW));

        assertThat(jobs.findByIdAndUserId(saved.id(), userId)).isPresent();
        assertThat(jobs.findByIdAndUserId(saved.id(), insertUser())).isEmpty();
    }

    /**
     * 워커 분리의 전제다. 같은 잡을 여러 워커가 동시에 집어도 선점에 성공하는 것은 하나뿐이어야
     * 하고, 시도 횟수도 한 번만 올라야 한다.
     */
    @Test
    void letsOnlyOneWorkerClaimTheSameJob() throws Exception {
        InterpretationJob job = jobs.save(
                InterpretationJob.userSubmitted(userId, InterpretationEntryPoint.DIRECT, "내일 3시에 회의", List.of(), NOW));

        int workers = 8;
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        try {
            List<Callable<Boolean>> claims = java.util.Collections.nCopies(workers, () -> jobs.claim(job.id(), NOW));
            long won = pool.invokeAll(claims).stream()
                    .map(InterpretationJobPersistenceTest::get)
                    .filter(Boolean::booleanValue)
                    .count();
            assertThat(won).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }

        InterpretationJob claimed = jobs.findById(job.id()).orElseThrow();
        assertThat(claimed.status()).isEqualTo(InterpretationJobStatus.RUNNING);
        assertThat(claimed.attempts()).isEqualTo(1);
    }

    /** 이미 끝난 잡은 되돌아가지 않는다. */
    @Test
    void refusesToClaimOrReleaseAFinishedJob() {
        InterpretationJob job = jobs.save(
                InterpretationJob.userSubmitted(userId, InterpretationEntryPoint.DIRECT, "내일 3시에 회의", List.of(), NOW));
        jobs.claim(job.id(), NOW);
        jobs.finishNoSchedule(job.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);

        assertThat(jobs.claim(job.id(), NOW)).isFalse();
        assertThat(jobs.release(job.id(), "boom")).isFalse();
        assertThat(jobs.findById(job.id()).orElseThrow().status()).isEqualTo(InterpretationJobStatus.NO_SCHEDULE);
    }

    /** 스윕이 여는 질의 둘. 아직 이른 잡은 건드리지 않는다. */
    @Test
    void findsOnlyTheJobsThatHaveBeenStuckLongEnough() {
        InterpretationJob stale = jobs.save(
                InterpretationJob.userSubmitted(userId, InterpretationEntryPoint.DIRECT, "오래된 것", List.of(), NOW));
        InterpretationJob fresh = jobs.save(InterpretationJob.userSubmitted(
                userId, InterpretationEntryPoint.DIRECT, "방금 것", List.of(), NOW.plusSeconds(120)));
        InterpretationJob abandoned = jobs.save(
                InterpretationJob.userSubmitted(userId, InterpretationEntryPoint.DIRECT, "버려진 것", List.of(), NOW));
        jobs.claim(abandoned.id(), NOW);

        assertThat(jobs.findStalePending(NOW.plusSeconds(60), 100))
                .containsExactly(stale.id())
                .doesNotContain(fresh.id());
        assertThat(jobs.findStaleRunning(NOW.plusSeconds(60), 100)).containsExactly(abandoned.id());
    }

    @Test
    void pinsAnExhaustedJobToFailed() {
        InterpretationJob job = jobs.save(
                InterpretationJob.userSubmitted(userId, InterpretationEntryPoint.DIRECT, "내일 3시에 회의", List.of(), NOW));
        for (int attempt = 0; attempt < 3; attempt++) {
            jobs.claim(job.id(), NOW);
            jobs.release(job.id(), "openrouter is down");
        }

        assertThat(jobs.failExhausted(3, NOW, 100)).hasSize(1);

        InterpretationJob failed = jobs.findById(job.id()).orElseThrow();
        assertThat(failed.status()).isEqualTo(InterpretationJobStatus.FAILED);
        assertThat(failed.lastError()).as("마지막 실패 원인을 한도 초과로 덮어쓰지 않는다").isEqualTo("openrouter is down");
    }

    /** 제공자의 재전송이 같은 메시지를 두 번 해석하게 두지 않는다. 판정은 부분 유니크 인덱스가 한다. */
    @Test
    void queuesAtMostOneJobPerReceivedMessage() {
        UUID messageId = insertReceivedMessage();

        assertThat(jobs.saveIfAbsent(
                        InterpretationJob.fromReceivedMessage(userId, "slack", "내일 3시에 회의", messageId, NOW)))
                .isPresent();
        assertThat(jobs.saveIfAbsent(
                        InterpretationJob.fromReceivedMessage(userId, "slack", "내일 3시에 회의", messageId, NOW)))
                .isEmpty();
    }

    /** 직접 입력은 원본 메시지가 없다. NULL이 유니크에 걸려 두 번째 해석이 막히면 안 된다. */
    @Test
    void letsManyDirectJobsExistWithoutASourceMessage() {
        assertThat(jobs.saveIfAbsent(
                        InterpretationJob.userSubmitted(userId, InterpretationEntryPoint.DIRECT, "하나", List.of(), NOW)))
                .isPresent();
        assertThat(jobs.saveIfAbsent(
                        InterpretationJob.userSubmitted(userId, InterpretationEntryPoint.DIRECT, "둘", List.of(), NOW)))
                .isPresent();
    }

    private static boolean get(Future<Boolean> future) {
        try {
            return future.get(Duration.ofSeconds(10).toSeconds(), java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("claim was interrupted", e);
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            throw new IllegalStateException("claim did not finish", e);
        }
    }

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

    private UUID insertReceivedMessage() {
        UUID connectionId = UUID.randomUUID();
        UUID messageId = UUID.randomUUID();
        transactions.executeWithoutResult(status -> {
            entityManager
                    .createNativeQuery(
                            """
                            INSERT INTO integration_connections
                                (id, user_id, provider_key, external_account_id, status,
                                 access_token, access_token_iv, connected_at)
                            VALUES (:id, :userId, 'slack', :account, 'CONNECTED',
                                 decode('00', 'hex'), decode('00', 'hex'), NOW())
                            """)
                    .setParameter("id", connectionId)
                    .setParameter("userId", userId)
                    .setParameter("account", "team:" + connectionId)
                    .executeUpdate();
            entityManager
                    .createNativeQuery(
                            """
                            INSERT INTO integration_received_messages
                                (id, connection_id, external_room_id, external_message_id, body,
                                 occurred_at, received_at)
                            VALUES (:id, :connectionId, 'room-1', :externalId, '내일 3시에 회의', NOW(), NOW())
                            """)
                    .setParameter("id", messageId)
                    .setParameter("connectionId", connectionId)
                    .setParameter("externalId", "message-" + messageId)
                    .executeUpdate();
        });
        return messageId;
    }
}
