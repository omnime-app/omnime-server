package com.jaeychoi.omnime.app.api.worker.run;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.scheduling.support.ScheduledMethodRunnable;
import org.springframework.util.ReflectionUtils;

import com.jaeychoi.omnime.domain.admin.worker.ResidentBeat;
import com.jaeychoi.omnime.domain.admin.worker.WorkerFailure;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunRepository;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunResult;
import com.jaeychoi.omnime.domain.admin.worker.WorkerRunRow;

import io.micrometer.observation.ObservationRegistry;

/**
 * 워커 메서드를 스케줄러가 부르는 것과 같은 길로 부른다 — 스프링의 {@link ScheduledMethodRunnable}이 관측을 열고, 거기 붙은
 * {@link WorkerRunObservationHandler}가 기록한다. 기록은 메모리에 남는다.
 */
public final class ObservedWorkerRuns implements WorkerRunRepository {

    private final List<WorkerRunResult> recorded = new ArrayList<>();
    private final ObservationRegistry registry = ObservationRegistry.create();
    private RuntimeException failWith;

    public ObservedWorkerRuns() {
        registry.observationConfig().observationHandler(new WorkerRunObservationHandler(provider(this)));
    }

    static ObjectProvider<WorkerRunRepository> provider(WorkerRunRepository runs) {
        return new StaticListableBeanFactory(Map.of("workerRunRepository", runs))
                .getBeanProvider(WorkerRunRepository.class);
    }

    /** {@code target}의 {@code method}를 한 회차로 돌린다. 회차 밖으로 나온 예외는 스케줄러처럼 그대로 올린다. */
    public void run(Object target, String method) {
        Method found = ReflectionUtils.findMethod(target.getClass(), method);
        if (found == null) {
            throw new IllegalArgumentException("no method " + method);
        }
        new ScheduledMethodRunnable(target, found, null, () -> registry).run();
    }

    /** 다음 기록부터 쓰기가 이 예외로 실패한다. */
    public void failWritesWith(RuntimeException failure) {
        this.failWith = failure;
    }

    public List<WorkerRunResult> recorded() {
        return List.copyOf(recorded);
    }

    public WorkerRunResult last() {
        return recorded.getLast();
    }

    @Override
    public void record(WorkerRunResult result, Instant now) {
        if (failWith != null) {
            throw failWith;
        }
        recorded.add(result);
    }

    @Override
    public void beat(ResidentBeat beat, Instant now) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<WorkerRunRow> findAll() {
        return List.of();
    }

    @Override
    public List<WorkerFailure> recentFailures(int perWorker) {
        return List.of();
    }

    @Override
    public int deleteFailuresBefore(Instant threshold) {
        return 0;
    }
}
