package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 평문으로 쌓여 있던 하위 작업 제목을 잠근 칸으로 옮긴다.
 *
 * <p><b>Flyway가 할 수 없는 일이라 여기 있다.</b> 잠그는 열쇠는 DB 밖에 있고 — 그것이 이 방식의
 * 전부다 — SQL은 그 열쇠를 보지 못한다.
 *
 * <p><b>기동할 때마다 돈다. 끝난 뒤에는 질의 한 번으로 끝난다</b>({@code title_enc IS NULL}이 0건).
 * 한 번만 도는 표식을 따로 두지 않는 까닭은, 그 표식이 실제 상태와 어긋나는 날 —
 * 배포가 중간에 죽거나 복원한 DB를 올릴 때 — 백필이 돌아야 할 자리에서 돌지 않기 때문이다.
 * <b>남은 행이 있는지가 곧 돌아야 하는지다.</b>
 *
 * <p><b>기동을 막지 않는다.</b> 여기서 실패해도 앱은 뜬다 — 읽기가 평문으로 떨어질 뿐이고,
 * 그 길은 아직 살아 있다. 옮기다 만 상태가 못 뜨는 상태보다 낫다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class ScheduleStepTitleBackfill implements ApplicationRunner {

    /**
     * 한 번에 옮기는 수. 크게 잡으면 그 트랜잭션이 행들을 오래 잡고, 작게 잡으면 질의가 늘 뿐이다.
     * 기동 경로라 서두를 이유가 없다.
     */
    private static final int BATCH_SIZE = 500;

    /**
     * 한 번 기동에 도는 묶음 수의 상한. 없으면 표가 클 때 기동이 하염없이 길어진다 —
     * 남은 것은 다음 기동이 이어 한다.
     */
    private static final int MAX_BATCHES = 200;

    private final ScheduleStepJpaRepository steps;

    /**
     * <b>{@code @Transactional}을 쓰지 않는 까닭</b>: 같은 빈 안에서 부르는 호출은 프록시를 지나지
     * 않아 애노테이션이 걸리지 않는다. 걸리지 않으면 읽어 온 엔티티가 붙어 있지 않아 <b>바꾼 값이
     * 조용히 사라진다</b> — 로그에는 "옮겼다"고 찍히는데 DB는 그대로인 가장 나쁜 모양이다.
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
                long remaining = steps.countByTitleEncIsNull();
                log.info("sealed {} schedule step titles, {} still in plain text", moved, remaining);
            }
        } catch (RuntimeException failed) {
            // 읽기는 아직 평문으로 떨어진다. 옮기다 만 상태가 못 뜨는 상태보다 낫다.
            log.error("schedule step title backfill stopped early: {}", failed.toString());
        }
    }

    /**
     * 묶음 하나를 잠근다. <b>트랜잭션이 여기에 있다</b> — 전체를 한 트랜잭션으로 묶으면 중간에 죽을 때
     * 옮긴 것이 통째로 사라지고, 다음 기동이 처음부터 다시 한다.
     */
    private int sealOneBatch() {
        return transactions.execute(status -> {
            List<ScheduleStepEntity> plain = steps.findAllByTitleEncIsNull(Limit.of(BATCH_SIZE));
            plain.forEach(ScheduleStepEntity::sealTitle);
            return plain.size();
        });
    }
}
