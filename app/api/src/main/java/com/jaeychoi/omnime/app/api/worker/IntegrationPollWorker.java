package com.jaeychoi.omnime.app.api.worker;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.integration.poll.DispatchPolledMessages;
import com.jaeychoi.omnime.domain.integration.poll.PollDueRooms;
import com.jaeychoi.omnime.domain.integration.poll.PrunePolledRooms;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 새 글을 알려 주지 않는 연동(네이버 밴드)의 고른 방을 주기적으로 읽어 선별 대기열에 싣는다.
 *
 * <p>{@link CalendarImportWorker}와 같은 모양이다. 워커는 1분마다 깨어 차례가 된 방만 읽고(한 방의 간격은 요금제가
 * 정한다), 이어서 보낼 상자를 비운다. 한 회차에서 둘을 잇는 이유는 방금 읽은 글이 다음 회차까지 1분을 기다리지 않게
 * 하려는 것이고, 싣기가 따로 실패해도 상자에 남아 다음 회차가 잇는다.
 *
 * <p>분산 락이 없다. 여러 대가 겹쳐 돌아도 방은 DB에서 집고 들어가고(SKIP LOCKED), 싣기가 겹쳐 같은 글을 두 번 실어도
 * 수신 저장의 유니크가 두 번째를 튕긴다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class IntegrationPollWorker {

    private final PollDueRooms pollDueRooms;
    private final DispatchPolledMessages dispatchPolledMessages;
    private final PrunePolledRooms prunePolledRooms;

    /** 개별 방의 실패는 유스케이스가 삼킨다. 여기서 잡는 것은 그 앞, 방을 집는 질의나 상자를 읽는 질의의 실패다. */
    @Scheduled(fixedDelayString = "${integration.poll.tick}")
    void pollAndDispatch() {
        try {
            int polled = pollDueRooms.pollDue();
            WorkerRun.processed(polled);
            int dispatched = dispatchPolledMessages.dispatch();
            if (polled > 0 || dispatched > 0) {
                log.info("integration poll read {} room(s), queued {} post(s)", polled, dispatched);
            }
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            WorkerRun.failed(failure);
            log.warn("integration poll round failed: {}", failure.toString(), failure);
        }
    }

    /** 한 문장 DELETE라 여러 대가 겹쳐 돌아도 안전하다. */
    @Scheduled(fixedDelayString = "${integration.poll.prune-interval}")
    void pruneSeenPosts() {
        try {
            int pruned = prunePolledRooms.prune();
            WorkerRun.processed(pruned);
            if (pruned > 0) {
                log.info("integration poll forgot {} old post fingerprint(s)", pruned);
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("integration poll prune failed: {}", failure.toString());
        }
    }
}
