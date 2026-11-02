package com.jaeychoi.omnime.app.api.worker;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.integration.calendarimport.SyncDueCalendarAccounts;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 외부 캘린더(네이버 예약)를 주기적으로 원본에 맞춘다.
 *
 * <p>{@link IntegrationTokenTouchWorker}와 같은 모양이다. 큐가 없고 할 일을 정하는 것은 시각뿐이라
 * {@code @Scheduled} 하나로 끝나고, 한 회차가 통째로 실패해도 다음 회차가 같은 계정을 다시 고른다.
 * {@code @EnableScheduling}은 {@link InterpretationWorker}에 이미 붙어 있다.
 *
 * <p>분산 락이 없다. 여러 대가 겹쳐 돌아도 계정 하나하나를 DB에서 집고 들어가므로 같은 계정을 둘이
 * 맞추지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class CalendarImportWorker {

    private final SyncDueCalendarAccounts syncDueCalendarAccounts;

    /** 개별 계정의 실패는 유스케이스가 삼킨다. 여기서 잡는 것은 그 앞, 대상을 고르는 질의의 실패다. */
    @Scheduled(fixedDelayString = "${integration.calendar-import.tick}")
    void syncDueAccounts() {
        try {
            int synced = syncDueCalendarAccounts.syncDue();
            WorkerRun.processed(synced);
            if (synced > 0) {
                log.info("calendar import synced {} account(s)", synced);
            }
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            WorkerRun.failed(failure);
            log.warn("calendar import round failed: {}", failure.toString(), failure);
        }
    }
}
