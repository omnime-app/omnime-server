package com.jaeychoi.omnime.app.api.worker.run;

import java.util.Optional;

/**
 * 정기 작업 한 회차가 워커 표에 알릴 것 — <b>워커만 아는 것</b> 셋이다: 처리 수, 잡아 삼킨 실패, 잠금 때문에 거른 회차.
 *
 * <p>회차의 시작·끝·밖으로 나온 예외는 {@link WorkerRunObservationHandler}가 워커를 고치지 않고 본다. 그런데 이 저장소의 워커는 거의 모두 실패를 잡아
 * 로그만 남기고 끝나므로(다음 회차가 다시 집는다), 밖에서 보면 실패한 회차도 정상으로 끝난 것처럼 보인다. 그래서 워커가 {@code catch} 안에서 한 줄로
 * 알린다.
 *
 * <p>회차는 스케줄러 스레드 하나에서 처음부터 끝까지 돌므로 스레드에 묶어 둔다. 회차 밖에서 부르면(시험이 워커 메서드를 직접 부를 때) 아무 일도 하지
 * 않는다 — 알리기가 워커의 동작을 바꾸는 일은 없다.
 */
public final class WorkerRun {

    private static final ThreadLocal<WorkerRun> CURRENT = new ThreadLocal<>();

    private Integer processed;
    private Throwable caught;
    private boolean skippedLock;

    private WorkerRun() {}

    /** 이번 회차가 처리한 수. 여러 번 부르면 더한다(단계가 여럿인 워커). */
    public static void processed(int count) {
        WorkerRun run = CURRENT.get();
        if (run != null) {
            run.processed = run.processed == null ? count : run.processed + count;
        }
    }

    /** 워커가 잡아 삼킨 실패. 회차는 실패로 남는다. 여러 번이면 처음 것만 요약에 남는다. */
    public static void failed(Throwable failure) {
        WorkerRun run = CURRENT.get();
        if (run != null && run.caught == null) {
            run.caught = failure;
        }
    }

    /** 다른 대가 잠금을 쥐고 있어 이번 회차를 걸렀다. */
    public static void skippedLock() {
        WorkerRun run = CURRENT.get();
        if (run != null) {
            run.skippedLock = true;
        }
    }

    /** 회차를 연다. 앞 회차가 닫히지 않고 남았다면 덮는다. */
    static void open() {
        CURRENT.set(new WorkerRun());
    }

    /** 회차를 닫고 알린 것을 돌려준다. 열린 적이 없으면 아무것도 알리지 않은 회차다. */
    static WorkerRun close() {
        WorkerRun run = CURRENT.get();
        CURRENT.remove();
        return run == null ? new WorkerRun() : run;
    }

    Optional<Integer> reportedProcessed() {
        return Optional.ofNullable(processed);
    }

    Optional<Throwable> caught() {
        return Optional.ofNullable(caught);
    }

    boolean wasSkippedForLock() {
        return skippedLock;
    }
}
