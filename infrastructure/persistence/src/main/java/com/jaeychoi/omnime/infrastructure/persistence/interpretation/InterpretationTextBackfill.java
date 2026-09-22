package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 제안과 해석 잡에 평문으로 쌓여 있던 글을 잠근 칸으로 옮긴다. 일정 쪽 백필과 같은 모양이고,
 * 같은 까닭으로 Flyway가 아니라 여기 있다 — <b>열쇠가 DB 밖에 있어 SQL은 보지 못한다.</b>
 *
 * <p>둘을 한 러너가 맡는 이유는 <b>같은 패키지의 같은 일</b>이기 때문이다. 순서는 상관없다.
 *
 * <p><b>기동을 막지 않는다.</b> 실패해도 읽기는 평문으로 떨어지고 그 길은 아직 살아 있다.
 */
@Slf4j
@Order(110)
@Component
@RequiredArgsConstructor
class InterpretationTextBackfill implements ApplicationRunner {

    private static final int BATCH_SIZE = 500;
    private static final int MAX_BATCHES = 200;

    private final ScheduleProposalJpaRepository proposals;
    private final InterpretationJobJpaRepository jobs;

    /**
     * {@code @Transactional}을 쓰지 않는 까닭은 앞선 백필들과 같다 — 같은 빈 안의 호출은 프록시를
     * 지나지 않아 <b>바꾼 값이 조용히 사라진다.</b>
     */
    private final TransactionTemplate transactions;

    @Value("${data.encryption.backfill.enabled:true}")
    private boolean enabled;

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        runOne(
                "interpretations",
                this::sealProposals,
                proposals::countByProposedTitleEncIsNullAndProposedTitleIsNotNull);
        runOne("interpretation jobs", this::sealJobs, jobs::countByInputTextEncIsNullAndInputTextIsNotNull);
    }

    private void runOne(String what, java.util.function.IntSupplier batch, java.util.function.LongSupplier remaining) {
        try {
            long moved = 0;
            for (int round = 0; round < MAX_BATCHES; round++) {
                int done = batch.getAsInt();
                if (done == 0) {
                    break;
                }
                moved += done;
            }
            if (moved > 0) {
                log.info("sealed {} {}, {} still in plain text", moved, what, remaining.getAsLong());
            }
        } catch (RuntimeException failed) {
            log.error("{} backfill stopped early: {}", what, failed.toString());
        }
    }

    private int sealProposals() {
        return transactions.execute(status -> {
            List<ScheduleProposalEntity> plain =
                    proposals.findByProposedTitleEncIsNullAndProposedTitleIsNotNull(Limit.of(BATCH_SIZE));
            plain.forEach(ScheduleProposalEntity::sealText);
            return plain.size();
        });
    }

    private int sealJobs() {
        return transactions.execute(status -> {
            List<InterpretationJobEntity> plain =
                    jobs.findByInputTextEncIsNullAndInputTextIsNotNull(Limit.of(BATCH_SIZE));
            plain.forEach(InterpretationJobEntity::sealText);
            return plain.size();
        });
    }
}
