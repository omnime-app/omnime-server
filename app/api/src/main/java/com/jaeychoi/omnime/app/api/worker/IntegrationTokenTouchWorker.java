package com.jaeychoi.omnime.app.api.worker;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.integration.connection.TouchIntegrationConnections;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 조용한 연동의 토큰을 주기적으로 미리 갈아 끼운다.
 *
 * <p>이 워커에는 큐가 없다. 할 일을 정하는 것은 시각뿐이므로 폴링 루프도 필요 없고, 되찾을 잃어버린
 * 잡도 없다 — 이번 회차가 통째로 실패해도 다음 회차가 같은 연동을 다시 고른다. 그래서 다른 두
 * 워커와 달리 {@code SmartLifecycle} 없이 {@code @Scheduled} 하나로 끝난다.
 *
 * <p>{@code @EnableScheduling}은 {@link InterpretationWorker}에 이미 붙어 있다. 여기 다시 붙이지
 * 않는다 — 워커를 끄면 주기 실행도 함께 꺼져야 한다는 그쪽의 의도가 여기에도 그대로 적용된다.
 *
 * <p><b>이 워커에는 분산 락이 없다. 그 대신 잠금이 연동마다 걸린다.</b> 여러 대로 늘리면 이 작업은
 * 인스턴스 수만큼 겹쳐 돌지만, {@link TouchIntegrationConnections}가 연동 하나하나를 DB에서 집고
 * 들어가므로 같은 연동에 갱신 요청이 둘 나가지 않는다. 워커 단위로 한 대만 통과시키는 것보다 이쪽이
 * 나은 이유는 <b>서로 다른 연동은 나눠 처리할 수 있기 때문</b>이고, 무엇보다 워커 단위 잠금으로는
 * 요청 경로의 지연 갱신과 겹치는 것을 막지 못한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class IntegrationTokenTouchWorker {

    private final TouchIntegrationConnections touchIntegrationConnections;

    /**
     * 개별 연동의 실패는 유스케이스가 이미 삼키고 넘어간다. 여기서 잡는 것은 그 앞, 대상을 고르는
     * 질의가 실패하는 경우다.
     *
     * <p>{@code RuntimeException}만 잡으면 {@code Error} 하나에 이 자리가 죽는다 — 해석 워커의 폴링
     * 루프가 실제로 그렇게 조용히 멈춘 적이 있다. 스케줄러는 예외를 삼키고 다음 회차를 돌리지만,
     * 무엇이 어디서 멈췄는지는 우리가 남겨야 한다.
     */
    @Scheduled(fixedDelayString = "${integration.token-touch.interval}")
    void touchExpiringConnections() {
        try {
            int refreshed = touchIntegrationConnections.touch();
            WorkerRun.processed(refreshed);
            if (refreshed > 0) {
                log.info("integration token touch refreshed {} connection(s)", refreshed);
            }
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            WorkerRun.failed(failure);
            log.warn("integration token touch failed: {}", failure.toString(), failure);
        }
    }
}
