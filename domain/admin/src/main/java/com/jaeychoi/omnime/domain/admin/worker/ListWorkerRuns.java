package com.jaeychoi.omnime.domain.admin.worker;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;

/**
 * 운영 상태판의 워커 표(VIEWER 이상). 이 서버가 아는 워커 전부에 줄을 세우고, 기록이 있으면 채운다 — 기록이 없는 워커는
 * {@link WorkerStatus#recorded()}가 {@code false}인 빈 줄이다. 기록만 있고 지금은 없는 워커(이름이 바뀌었거나 없어졌다)는 뒤에 붙인다.
 */
@RequiredArgsConstructor
public class ListWorkerRuns {

    /** 줄마다 실을 최근 실패 수. 표가 부풀지 않게 몇 개만. */
    static final int RECENT_FAILURES_PER_WORKER = 3;

    private final KnownWorkers knownWorkers;
    private final WorkerRunRepository runs;
    private final Clock clock;

    public WorkerBoard list() {
        Map<String, WorkerRunRow> rows = runs.findAll().stream()
                .collect(Collectors.toMap(WorkerRunRow::workerName, row -> row, (a, b) -> a, LinkedHashMap::new));
        Map<String, List<WorkerFailure>> failures = runs.recentFailures(RECENT_FAILURES_PER_WORKER).stream()
                .collect(Collectors.groupingBy(WorkerFailure::workerName));

        List<KnownWorker> known = new ArrayList<>(knownWorkers.list());
        known.sort(Comparator.comparing(KnownWorker::kind).thenComparing(KnownWorker::name));

        List<WorkerStatus> statuses = new ArrayList<>();
        for (KnownWorker worker : known) {
            WorkerRunRow row = rows.remove(worker.name());
            statuses.add(
                    row == null
                            ? WorkerStatus.notRecorded(worker)
                            : WorkerStatus.of(worker, row, true, failures.getOrDefault(worker.name(), List.of())));
        }
        for (WorkerRunRow gone : rows.values()) {
            statuses.add(WorkerStatus.of(null, gone, false, failures.getOrDefault(gone.workerName(), List.of())));
        }
        return new WorkerBoard(clock.instant(), List.copyOf(statuses));
    }
}
