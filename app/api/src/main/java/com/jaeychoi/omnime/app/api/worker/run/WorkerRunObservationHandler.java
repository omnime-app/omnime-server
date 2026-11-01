package com.jaeychoi.omnime.app.api.worker.run;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.support.ScheduledTaskObservationContext;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.domain.admin.worker.WorkerErrorSummary;
import com.jaeychoi.omnime.domain.admin.worker.WorkerOutcome;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunRepository;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunResult;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import lombok.extern.slf4j.Slf4j;

/**
 * 모든 {@code @Scheduled} 회차를 워커 표에 남기는 장치 하나. 워커를 하나하나 감싸지 않는다.
 *
 * <p><b>스프링이 이미 회차마다 여는 관측(Observation)에 손잡이를 다는 방식이다.</b> 스프링은 {@code @Scheduled} 메서드를 부를 때마다
 * {@code tasks.scheduled.execution} 관측을 열고 닫으며, 부트가 그 관측을 등록부에 이어 둔다. 여기는 그 등록부에 붙는 처리기라 워커 빈을 프록시로
 * 감싸지 않고(AOP 의존도 더하지 않는다) 워커의 트랜잭션·스레드·주기도 그대로다. 회차가 끝난 <b>뒤</b> 같은 스레드에서 upsert 한 번을 한다 — 워커의
 * 트랜잭션은 그때 이미 끝나 있다.
 *
 * <p><b>기록이 워커를 실패하게 만들지 않는다.</b> 쓰기가 실패하면 로그 한 줄로 삼킨다. 워커 표가 하루 비는 것이 워커가 하루 멈추는 것보다 낫다.
 *
 * <p>워커 이름은 {@code <클래스>.<메서드>}다(예: {@code TeamLifecycleWorker.advance}). 클래스 하나에 주기 작업이 둘인 워커가 있다.
 */
@Slf4j
@Component
public class WorkerRunObservationHandler implements ObservationHandler<ScheduledTaskObservationContext> {

    private static final String STARTED_AT = WorkerRunObservationHandler.class.getName() + ".startedAt";

    /**
     * 늦게 꺼낸다. 관측 등록부는 기동 초반에 만들어지고 이 처리기를 바로 들이는데, 그때 저장소까지 끌고 오면 데이터소스가 등록부보다 먼저 서야 한다.
     */
    private final ObjectProvider<WorkerRunRepository> runs;

    private final Clock clock = Clock.systemUTC();

    public WorkerRunObservationHandler(ObjectProvider<WorkerRunRepository> runs) {
        this.runs = runs;
    }

    static String workerName(ScheduledTaskObservationContext context) {
        return context.getTargetClass().getSimpleName() + "."
                + context.getMethod().getName();
    }

    @Override
    public boolean supportsContext(Observation.Context context) {
        return context instanceof ScheduledTaskObservationContext;
    }

    @Override
    public void onStart(ScheduledTaskObservationContext context) {
        context.put(STARTED_AT, clock.instant());
        WorkerRun.open();
    }

    @Override
    public void onStop(ScheduledTaskObservationContext context) {
        WorkerRun run = WorkerRun.close();
        Instant finishedAt = clock.instant();
        Instant startedAt =
                Optional.ofNullable(context.<Instant>get(STARTED_AT)).orElse(finishedAt);
        WorkerRunResult result = result(workerName(context), startedAt, finishedAt, context.getError(), run);
        try {
            runs.getObject().record(result, finishedAt);
        } catch (RuntimeException failure) {
            // 원인 클래스만 남긴다. 회차마다 같은 스택이 쌓여 로그를 덮지 않게.
            log.warn(
                    "worker run was not recorded for {}: {}",
                    result.workerName(),
                    failure.getClass().getName());
        }
    }

    static WorkerRunResult result(
            String workerName, Instant startedAt, Instant finishedAt, Throwable thrown, WorkerRun run) {
        if (thrown != null) {
            return new WorkerRunResult(
                    workerName,
                    startedAt,
                    finishedAt,
                    WorkerOutcome.FAILED,
                    run.reportedProcessed(),
                    Optional.of(WorkerErrorSummary.thrown(thrown)));
        }
        Optional<Throwable> caught = run.caught();
        if (caught.isPresent()) {
            return new WorkerRunResult(
                    workerName,
                    startedAt,
                    finishedAt,
                    WorkerOutcome.FAILED,
                    run.reportedProcessed(),
                    Optional.of(WorkerErrorSummary.caught(caught.get())));
        }
        WorkerOutcome outcome = run.wasSkippedForLock() ? WorkerOutcome.SKIPPED_LOCK : WorkerOutcome.OK;
        return new WorkerRunResult(
                workerName, startedAt, finishedAt, outcome, run.reportedProcessed(), Optional.empty());
    }
}
