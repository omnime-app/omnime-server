package com.jaeychoi.omnime.infrastructure.persistence.integration;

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
 * 메신저에서 받은 메시지 본문을 잠근 칸으로 옮긴다. <b>제목의 출처가 여기다</b> — 일정만 잠그고
 * 이 표를 두면 같은 문장이 pg_dump 한 벌에서 그대로 읽힌다.
 *
 * <p>Flyway가 아니라 여기 있는 까닭과 {@code @Transactional}을 쓰지 않는 까닭은 앞선 백필들과 같다.
 */
@Slf4j
@Order(120)
@Component
@RequiredArgsConstructor
class ReceivedMessageTextBackfill implements ApplicationRunner {

    private static final int BATCH_SIZE = 500;
    private static final int MAX_BATCHES = 200;

    private final ReceivedMessageJpaRepository messages;
    private final TransactionTemplate transactions;

    @Value("${data.encryption.backfill.enabled:true}")
    private boolean enabled;

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        try {
            long moved = 0;
            for (int round = 0; round < MAX_BATCHES; round++) {
                int done = sealOneBatch();
                if (done == 0) {
                    break;
                }
                moved += done;
            }
            if (moved > 0) {
                log.info("sealed {} received messages, {} still in plain text", moved, messages.countByBodyEncIsNull());
            }
        } catch (RuntimeException failed) {
            log.error("received message backfill stopped early: {}", failed.toString());
        }
    }

    private int sealOneBatch() {
        return transactions.execute(status -> {
            List<ReceivedMessageEntity> plain = messages.findByBodyEncIsNull(Limit.of(BATCH_SIZE));
            plain.forEach(ReceivedMessageEntity::sealText);
            return plain.size();
        });
    }
}
