package com.jaeychoi.omnime.app.api.worker;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.config.ShiftOvertimeProperties;
import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.schedule.overtime.AskShiftOvertimes;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 근무가 끝나면 "연장 근무를 했나요?"를 근무마다 한 번 묻는다({@link AskShiftOvertimes}, 연장 기획 Q1).
 *
 * <p><b>여러 대가 함께 돈다. 회차 잠금은 없다.</b> 근무 × 사람 줄을 {@code INSERT … ON CONFLICT DO NOTHING}으로 먼저 넣은 쪽만
 * 보내고, 발송 원장({@code push_deliveries})이 한 번 더 막는다. 줄과 발송 기록은 한 트랜잭션으로 커밋되고, 보내다 실패하면 발송 기록이
 * 다시 보낸다({@code PushRetryWorker}) — 같은 알림은 상태 줄과 알림 열쇠가 막는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ShiftOvertimeAskWorker {

    private final AskShiftOvertimes asks;
    private final ShiftOvertimeProperties properties;

    @Scheduled(fixedDelayString = "${schedule.shift-overtime-ask.interval}")
    void askDue() {
        try {
            int asked = asks.askDue(properties.batchSize());
            WorkerRun.processed(asked);
            if (asked > 0) {
                log.info("shift overtime asked {} shifts", asked);
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("shift overtime asks failed: {}", failure.toString(), failure);
        }
    }
}
