package com.jaeychoi.omnime.infrastructure.persistence.schedule;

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
 * 평문으로 쌓여 있던 일정의 제목·설명·장소를 잠근 칸으로 옮긴다. 하위 작업 제목을 옮기는
 * {@link ScheduleStepTitleBackfill}과 같은 모양이고, 같은 까닭으로 Flyway가 아니라 여기 있다 —
 * <b>열쇠가 DB 밖에 있어 SQL은 그것을 보지 못한다.</b>
 *
 * <p><b>검색이 이것에 기댄다.</b> 잠기지 않은 행은 평문 칸으로 읽히므로 결과가 틀리지는 않지만,
 * 잠긴 칸이 비어 있는 동안에는 지키려던 것이 지켜지지 않는다. 그래서 기동할 때마다 남은 것을 확인한다.
 */
@Slf4j
@Order(100)
@Component
@RequiredArgsConstructor
class ScheduleTextBackfill implements ApplicationRunner {

    private static final int BATCH_SIZE = 500;
    private static final int MAX_BATCHES = 200;

    private final ScheduleJpaRepository schedules;

    /**
     * {@code @Transactional}을 쓰지 않는 까닭은 {@link ScheduleStepTitleBackfill}과 같다 — 같은 빈
     * 안의 호출은 프록시를 지나지 않아 <b>바꾼 값이 조용히 사라진다.</b>
     */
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
            for (int batch = 0; batch < MAX_BATCHES; batch++) {
                int done = sealOneBatch();
                if (done == 0) {
                    break;
                }
                moved += done;
            }
            if (moved > 0) {
                log.info("sealed {} schedules, {} still in plain text", moved, schedules.countByTitleEncIsNull());
            }
        } catch (RuntimeException failed) {
            // 읽기는 아직 평문으로 떨어진다. 옮기다 만 상태가 못 뜨는 상태보다 낫다.
            log.error("schedule text backfill stopped early: {}", failed.toString());
        }
    }

    private int sealOneBatch() {
        return transactions.execute(status -> {
            List<ScheduleEntity> plain = schedules.findAllByTitleEncIsNull(Limit.of(BATCH_SIZE));
            plain.forEach(ScheduleEntity::sealText);
            return plain.size();
        });
    }
}
