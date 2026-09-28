package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCostBudget;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 한 달 AI 비용 예산을 실제 스키마에 건다. 판정이 사용량 장부와 잡 표를 함께 읽고, 동시에 온 메시지를 자문 잠금이 줄
 * 세운다 — 둘 다 Postgres에서만 드러난다.
 *
 * <p><b>예산은 메신저 자동 분석만 거른다.</b> 사용자가 보낸 요청은 횟수만 본다. 예산은 모두 달러다 — 한도 0.05, 요청
 * 하나의 최악 비용 0.01.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class AiCostBudgetBoundaryTest {

    private static final Instant NOW = Instant.parse("2026-09-05T00:00:00Z");
    private static final Instant MONTH_STARTS_AT = Instant.parse("2026-09-01T00:00:00Z");
    private static final Instant MONTH_RESETS_AT = Instant.parse("2026-10-01T00:00:00Z");
    private static final int PLENTY = 1000;
    private static final AiCostBudget BUDGET = new AiCostBudget(
            true,
            new BigDecimal("0.05"),
            new BigDecimal("0.01"),
            new BigDecimal("0.0000004"),
            new BigDecimal("0.0000016"));

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private InterpretationJobJpaRepository jobJpaRepository;

    @Autowired
    private InterpretationJobMessageJpaRepository messageJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private InterpretationJobRepository jobs;
    private TransactionTemplate transactions;
    private UUID userId;

    @BeforeEach
    void setUp() {
        transactions = new TransactionTemplate(transactionManager);
        jobs = new JpaInterpretationJobRepository(jobJpaRepository, messageJpaRepository, transactions);
        transactions.executeWithoutResult(status -> {
            entityManager.createNativeQuery("DELETE FROM ai_usage_records").executeUpdate();
            entityManager.createNativeQuery("DELETE FROM interpretation_jobs").executeUpdate();
        });
        userId = insertUser();
    }

    @Test
    void readsAMessageWhileTheBudgetHasRoom() {
        spent("0.03", false);

        assertThat(saveReceived(insertReceivedMessage())).isPresent();
    }

    /** 0.045를 썼으면 최악 0.01짜리 메시지 하나가 들어갈 자리가 없다. */
    @Test
    void skipsAMessageWhoseWorstCostWouldPassTheBudget() {
        spent("0.045", true);

        assertThat(saveReceived(insertReceivedMessage())).isEmpty();
    }

    /** 사용자가 보낸 요청은 횟수만 본다. 예산을 한참 넘겨 써도 횟수가 남아 있으면 받는다. */
    @Test
    void neverHoldsARequestTheUserSentWhileTheCountRemains() {
        spent("10", false);

        assertThat(jobs.saveIfWithinQuota(submitted(), PLENTY, MONTH_STARTS_AT, MONTH_RESETS_AT))
                .isPresent();
    }

    /** 사용자가 쓴 비용도 합계에 든다. 사용자가 많이 쓴 달에는 메신저가 먼저 멈춘다. */
    @Test
    void countsWhatTheUserSpentAgainstTheMessenger() {
        spent("0.045", false);

        assertThat(saveReceived(insertReceivedMessage())).isEmpty();
    }

    /** 아직 모델을 부르지 않은 요청도 최악 비용만큼 자리를 차지한다 — 사용자가 보낸 것도, 메신저 것도. */
    @Test
    void reservesTheWorstCostForEveryRequestStillWaiting() {
        spent("0.02", false);
        assertThat(jobs.saveIfWithinQuota(submitted(), PLENTY, MONTH_STARTS_AT, MONTH_RESETS_AT))
                .isPresent();
        assertThat(saveReceived(insertReceivedMessage())).isPresent();

        assertThat(saveReceived(insertReceivedMessage()))
                .as("0.02 + 대기 둘 0.02 + 새것 0.01 = 0.05 — 딱 들어간다")
                .isPresent();
        assertThat(saveReceived(insertReceivedMessage())).as("대기가 셋이면 0.06").isEmpty();
    }

    /** OpenAI 직접 호출은 비용을 알려 주지 않는다. 0원으로 세면 공짜로 보이니 토큰 수로 센다. */
    @Test
    void countsAnUnreportedCallByItsTokens() {
        // 100,000 × 0.0000004 + 1,000 × 0.0000016 = 0.0416
        record(null, 100_000, 1_000, false);

        assertThat(saveReceived(insertReceivedMessage())).isEmpty();
    }

    /** 메시지가 한꺼번에 몰려와도 예산이 받는 만큼만 읽는다. 읽은 하나하나가 모델 호출이다. */
    @Test
    void readsExactlyWhatTheBudgetAllowsWhenMessagesArriveTogether() throws Exception {
        spent("0.02", true);
        List<UUID> messages = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            messages.add(insertReceivedMessage());
        }

        List<Optional<InterpretationJob>> results = allAtOnce(messages);

        assertThat(results.stream().filter(Optional::isPresent).count()).isEqualTo(3);
    }

    @Test
    void readsTheSameMessageOnlyOnce() {
        UUID messageId = insertReceivedMessage();

        assertThat(saveReceived(messageId)).isPresent();
        assertThat(saveReceived(messageId)).isEmpty();
    }

    @Test
    void anUnlimitedBudgetNeverSkips() {
        spent("10", true);

        assertThat(jobs.saveReceivedIfWithinBudget(
                        received(insertReceivedMessage()), MONTH_STARTS_AT, MONTH_RESETS_AT, AiCostBudget.unlimited()))
                .isPresent();
    }

    /** 지난달 쓴 것은 이번 달 예산에 들지 않는다. */
    @Test
    void doesNotCountLastMonth() {
        recordAt("0.05", true, Instant.parse("2026-08-31T23:00:00Z"));

        assertThat(saveReceived(insertReceivedMessage())).isPresent();
    }

    private Optional<InterpretationJob> saveReceived(UUID messageId) {
        return jobs.saveReceivedIfWithinBudget(received(messageId), MONTH_STARTS_AT, MONTH_RESETS_AT, BUDGET);
    }

    private InterpretationJob received(UUID messageId) {
        return InterpretationJob.fromReceivedMessage(userId, "slack", "내일 3시에 회의", messageId, NOW);
    }

    private InterpretationJob submitted() {
        return InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "내일 3시에 회의", List.of(), List.of(), NOW),
                false,
                false);
    }

    private List<Optional<InterpretationJob>> allAtOnce(List<UUID> messages) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(messages.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Optional<InterpretationJob>>> futures = new ArrayList<>();
            for (UUID messageId : messages) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return saveReceived(messageId);
                }));
            }
            start.countDown();
            List<Optional<InterpretationJob>> results = new ArrayList<>();
            for (Future<Optional<InterpretationJob>> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private void spent(String usd, boolean automatic) {
        recordAt(usd, automatic, NOW);
    }

    private void recordAt(String usd, boolean automatic, Instant calledAt) {
        insertUsage(new BigDecimal(usd), 0, 0, automatic, calledAt);
    }

    private void record(BigDecimal usd, int input, int output, boolean automatic) {
        insertUsage(usd, input, output, automatic, NOW);
    }

    private void insertUsage(BigDecimal usd, int input, int output, boolean automatic, Instant calledAt) {
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery(
                        """
                        INSERT INTO ai_usage_records (id, user_id, prompt, automatic, model, input_tokens, output_tokens,
                                                      cached_input_tokens, reasoning_tokens, cost_usd, called_at)
                        VALUES (:id, :userId, 'schedule-changes-2026-09-24', :automatic, 'openai/gpt-4.1-mini',
                                :input, :output, 0, 0, :cost, CAST(:calledAt AS TIMESTAMPTZ))
                        """)
                .setParameter("id", UUID.randomUUID())
                .setParameter("userId", userId)
                .setParameter("automatic", automatic)
                .setParameter("input", input)
                .setParameter("output", output)
                .setParameter("cost", usd)
                .setParameter("calledAt", calledAt.toString())
                .executeUpdate());
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, 'Asia/Seoul')")
                .setParameter("id", id)
                .setParameter("nickname", "budget-" + id.toString().substring(0, 8))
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
                                 access_token_enc, connected_at)
                            VALUES (:id, :userId, 'slack', :account, 'CONNECTED',
                                 decode('00', 'hex'), NOW())
                            """)
                    .setParameter("id", connectionId)
                    .setParameter("userId", userId)
                    .setParameter("account", "team:" + connectionId)
                    .executeUpdate();
            entityManager
                    .createNativeQuery(
                            """
                            INSERT INTO integration_received_messages
                                (id, connection_id, external_room_id, external_message_id, body_enc,
                                 occurred_at, received_at)
                            VALUES (:id, :connectionId, 'room-1', :externalId, '\\x01'::bytea, NOW(), NOW())
                            """)
                    .setParameter("id", messageId)
                    .setParameter("connectionId", connectionId)
                    .setParameter("externalId", "message-" + messageId)
                    .executeUpdate();
        });
        return messageId;
    }
}
