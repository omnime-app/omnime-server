package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;

/**
 * 제안 저장소가 마이그레이션이 만든 스키마와 맞물리는지 실제 Postgres에 걸어 확인한다. 특히 진단
 * 기록 — 모델의 응답 원문은 우리 스키마를 벗어난 답일 때가 가장 보고 싶은 순간이라, 그런 값이
 * 컬럼에 들어가는지를 인메모리 페이크로는 증명할 수 없다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class ScheduleProposalPersistenceTest {

    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00:00+09:00");

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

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
    private ScheduleProposalJpaRepository proposalJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private ScheduleProposalRepository proposals;
    private TransactionTemplate transactions;
    private UUID userId;

    @BeforeEach
    void setUp() {
        proposals = new JpaScheduleProposalRepository(proposalJpaRepository);
        transactions = new TransactionTemplate(transactionManager);
        userId = insertUser();
    }

    /** 잘못 읽힌 제안의 원인을 나중에 좁힐 수 있는 유일한 증거다. 저장되지 않으면 영원히 사라진다. */
    @Test
    void storesTheModelNameAndTheRawResponseAlongsideThePromptVersion() {
        InterpretationTrace trace = new InterpretationTrace(
                "schedule-extraction-2026-08-31",
                "openai/gpt-4.1-mini-2025-04-14",
                "{\"title\":\"스터디\",\"startAt\":null,\"recurrence\":\"WEEKLY\",\"confidence\":0.6}");

        ScheduleProposal saved = proposals.save(pending(trace));

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow().trace())
                .isEqualTo(trace);
    }

    /**
     * 응답 원문은 잘린 채로 들어오므로 유효한 JSON이 아닐 수 있다. 컬럼이 JSONB로 남아 있었다면
     * 모델이 이상하게 답한 바로 그 경우에 저장부터 실패했을 것이다.
     */
    @Test
    void storesAResponseThatIsNotValidJson() {
        InterpretationTrace trace = new InterpretationTrace("p", "m", "{\"title\":\"스터디\",\"startA…[truncated]");

        ScheduleProposal saved = proposals.save(pending(trace));

        assertThat(proposals
                        .findByIdAndUserId(saved.id(), userId)
                        .orElseThrow()
                        .trace()
                        .rawResponse())
                .isEqualTo("{\"title\":\"스터디\",\"startA…[truncated]");
    }

    /**
     * 같은 입력에서 나온 제안들은 한 묶음으로 보여야 한다. 테이블을 나누지 않고 nullable 컬럼으로 둔
     * 선택이 실제 스키마에서 성립하는지 확인한다 — 한 건짜리 제안은 묶음 없이 그대로 저장된다.
     */
    @Test
    void roundTripsTheGroupAndTheTruncationFlag() {
        UUID groupId = UUID.randomUUID();
        ScheduleDraft draft = new ScheduleDraft("국어", START_AT, null, false, null, null, null, null, null);
        ScheduleProposal grouped = proposals.save(ScheduleProposal.pending(
                userId, groupId, ProposalType.CREATE, 0.9, true, "시간표", draft, InterpretationTrace.unknown()));
        ScheduleProposal alone = proposals.save(pending(InterpretationTrace.unknown()));

        assertThat(proposals.findByIdAndUserId(grouped.id(), userId).orElseThrow())
                .satisfies(found -> {
                    assertThat(found.groupId()).isEqualTo(groupId);
                    assertThat(found.truncated()).isTrue();
                });
        assertThat(proposals.findByIdAndUserId(alone.id(), userId).orElseThrow())
                .satisfies(found -> {
                    assertThat(found.groupId()).isNull();
                    assertThat(found.truncated()).isFalse();
                });
    }

    private ScheduleProposal pending(InterpretationTrace trace) {
        ScheduleDraft draft = new ScheduleDraft("스터디", START_AT, null, false, null, null, null, null, null);
        return ScheduleProposal.pending(
                userId, null, ProposalType.CREATE, 0.6, false, "오늘부터 오후 4시 스터디 매주", draft, trace);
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
}
