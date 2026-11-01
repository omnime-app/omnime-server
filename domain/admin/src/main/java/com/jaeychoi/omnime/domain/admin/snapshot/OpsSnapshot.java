package com.jaeychoi.omnime.domain.admin.snapshot;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 운영 상태판 한 장(관리 콘솔 개편 5-1). 수집기가 주기(기본 30초)마다 한 번 만들고, 콘솔은 이것만 읽는다 — 관리자가 몇 명이 보든 Redis·DB 호출 수는 같다.
 *
 * <p><b>개수와 시각만 든다.</b> 회원 id·방·글은 없다. 가장 오래 기다린 것도 그 시각 하나다.
 *
 * <p>한쪽 원천을 못 읽으면 그쪽만 비어 있다({@code redis}·{@code database}·{@code process} 중 그것이 null). 지어낸 0을 넣지 않는다 — 0은 "비어 있다"는 뜻이라 "못
 * 읽었다"와 섞이면 안 된다.
 */
public record OpsSnapshot(Instant capturedAt, RedisReadings redis, DatabaseReadings database, ProcessReadings process) {

    /**
     * Redis에서 O(1)·O(log N) 명령으로만 읽은 값. 대기열 길이는 깨우기 신호의 수라 상태 원본(DB)의 보조 지표다.
     *
     * @param interpretationJobs {@code LLEN} 해석 잡 대기열
     * @param screening {@code LLEN} 선별 대기열
     * @param rosterSolveRuns {@code LLEN} 근무표 계산 대기열
     * @param bundlesDue {@code ZCARD} 읽을 때를 적어 둔 방
     * @param bundlesOverdue {@code ZCOUNT -inf now} 읽을 때가 지난 방
     * @param bundlesClaimed {@code ZCARD} 내준 묶음
     * @param bundlesClaimStalled {@code ZCOUNT -inf (now - claim-lease)} 내준 뒤 끝을 알리지 않은 묶음
     * @param eventSubscribers {@code PUBSUB NUMSUB} 해석 사건 채널을 구독한 연결 수(인스턴스 수이지 사용자 수가 아니다). 셀 수 없는 드라이버면 -1
     * @param workerLocks {@code PTTL} 정기 작업 잠금마다 지금 도는 회차가 있는지와 남은 잠금 시간
     */
    public record RedisReadings(
            long interpretationJobs,
            long screening,
            long rosterSolveRuns,
            long bundlesDue,
            long bundlesOverdue,
            long bundlesClaimed,
            long bundlesClaimStalled,
            long eventSubscribers,
            List<WorkerLock> workerLocks) {

        public RedisReadings {
            workerLocks = List.copyOf(workerLocks);
        }
    }

    /**
     * 잠금 하나. {@code PTTL}이 -2(키 없음)면 아무도 돌지 않는다. -1(수명 없음)은 잠금 규칙상 나오면 안 되는 값이라 그대로 싣는다.
     *
     * @param ttlMillis 남은 밀리초. 잡혀 있지 않으면 null
     */
    public record WorkerLock(String name, boolean held, Long ttlMillis) {

        public static WorkerLock fromPttl(String name, long pttl) {
            if (pttl == -2) {
                return new WorkerLock(name, false, null);
            }
            return new WorkerLock(name, true, pttl);
        }
    }

    /**
     * 수집한 인스턴스의 프로세스 지표(관리 콘솔 개편 Q2 ①). 지표가 없으면(예: 커넥션 풀 지표가 아직 등록되지 않음) 그 칸만 null이다.
     *
     * @param heapUsedBytes 힙 사용량(영역 합)
     * @param heapMaxBytes 힙 상한(영역 합). 상한이 정해지지 않은 영역은 뺀다
     * @param gcPauseMaxMillis 최근 GC 멈춤 중 가장 긴 것 — 지표 레지스트리의 감쇠 창(약 2분) 안의 최댓값
     * @param gcPauseTotalMillis 지난 수집 뒤로 GC가 멈춘 시간의 합. 그 인스턴스의 첫 수집에서는 null
     * @param processCpuUsage 프로세스 CPU 사용률(0~1)
     * @param liveThreads 살아 있는 스레드 수
     * @param dbConnectionsActive 커넥션 풀 사용 중
     * @param dbConnectionsIdle 커넥션 풀 쉬는 중
     * @param dbConnectionsPending 커넥션을 기다리는 스레드
     */
    public record ProcessReadings(
            Long heapUsedBytes,
            Long heapMaxBytes,
            Long gcPauseMaxMillis,
            Long gcPauseTotalMillis,
            Double processCpuUsage,
            Long liveThreads,
            Long dbConnectionsActive,
            Long dbConnectionsIdle,
            Long dbConnectionsPending) {}

    /** DB 큐 표에서 부분 색인을 타는 조건으로만 센 값. 시각은 그 줄에서 가장 오래 기다린 것이고, 없으면 null이다. */
    public record DatabaseReadings(
            InterpretationJobs interpretationJobs,
            RosterSolveRuns rosterSolveRuns,
            SupportCases supportCases,
            MarketingPush marketingPush,
            PollRooms pollRooms,
            CalendarConnections calendarConnections,
            PendingActions pendingActions,
            IntegrationDisconnects integrationDisconnects) {}

    /** {@code stuck}: RUNNING인데 {@code started_at}이 기준(기본 10분)보다 이른 것. */
    public record InterpretationJobs(
            long pending,
            Instant oldestPendingQueuedAt,
            long running,
            Instant oldestRunningStartedAt,
            long stuck,
            long waiting) {}

    /** {@code leaseExpired}: RUNNING인데 lease가 지난 것 — 풀이기가 물고 죽었다. */
    public record RosterSolveRuns(long queued, Instant oldestQueuedAt, long running, long leaseExpired) {}

    /** 분류 중·조사 중, 그리고 답을 기다리는데 운영 채널에 올리지 못한 건. */
    public record SupportCases(
            long triaging,
            Instant oldestTriagingAt,
            long investigating,
            Instant oldestInvestigatingAt,
            long awaitingUnposted,
            Instant oldestUnpostedAt) {}

    /** {@code claimStale}: 가져간 채 claim-timeout이 지나도 결과가 없는 받는 사람. */
    public record MarketingPush(long pending, long claimed, long claimStale) {}

    /** 다음 차례({@code next_poll_at})가 지난 방. */
    public record PollRooms(long due, Instant oldestDueAt) {}

    /** 서버가 맞추는(네이버) 연결 중 이어진 것, 한 번도 맞추지 않은 것, 가장 오래 맞추지 않은 때. */
    public record CalendarConnections(long serverConnected, long neverSynced, Instant oldestSyncedAt) {}

    /** 확인을 기다리는 Omni 카드와 실행 중인 것. */
    public record PendingActions(long pending, Instant oldestPendingAt, long running) {}

    /** 연동 해제를 요청받아 아직 끝내지 않은 연결. */
    public record IntegrationDisconnects(long requested, Instant oldestRequestedAt) {}

    /**
     * 추세 표에 쌓는 납작한 값 — 이름 → 정수. 개수는 그대로, "가장 오래" 시각은 {@code capturedAt}까지의 초({@code *AgeSeconds})로 바꾼다.
     * 잠금은 잡혀 있으면 1이다. CPU 사용률은 천분율({@code process.cpuPermille}), 힙은 MiB로 바꾼다. 못 읽은 원천의 이름은 빠진다(0으로 채우지 않는다).
     */
    public Map<String, Long> gauges() {
        Map<String, Long> gauges = new LinkedHashMap<>();
        if (redis != null) {
            gauges.put("redis.interpretationJobs", redis.interpretationJobs());
            gauges.put("redis.screening", redis.screening());
            gauges.put("redis.rosterSolveRuns", redis.rosterSolveRuns());
            gauges.put("redis.bundlesDue", redis.bundlesDue());
            gauges.put("redis.bundlesOverdue", redis.bundlesOverdue());
            gauges.put("redis.bundlesClaimed", redis.bundlesClaimed());
            gauges.put("redis.bundlesClaimStalled", redis.bundlesClaimStalled());
            gauges.put("redis.eventSubscribers", redis.eventSubscribers());
            gauges.put(
                    "redis.workerLocksHeld",
                    redis.workerLocks().stream().filter(WorkerLock::held).count());
        }
        if (database != null) {
            InterpretationJobs jobs = database.interpretationJobs();
            gauges.put("interpretationJobs.pending", jobs.pending());
            age(gauges, "interpretationJobs.oldestPendingAgeSeconds", jobs.oldestPendingQueuedAt());
            gauges.put("interpretationJobs.running", jobs.running());
            age(gauges, "interpretationJobs.oldestRunningAgeSeconds", jobs.oldestRunningStartedAt());
            gauges.put("interpretationJobs.stuck", jobs.stuck());
            gauges.put("interpretationJobs.waiting", jobs.waiting());

            RosterSolveRuns solves = database.rosterSolveRuns();
            gauges.put("rosterSolveRuns.queued", solves.queued());
            age(gauges, "rosterSolveRuns.oldestQueuedAgeSeconds", solves.oldestQueuedAt());
            gauges.put("rosterSolveRuns.running", solves.running());
            gauges.put("rosterSolveRuns.leaseExpired", solves.leaseExpired());

            SupportCases cases = database.supportCases();
            gauges.put("supportCases.triaging", cases.triaging());
            age(gauges, "supportCases.oldestTriagingAgeSeconds", cases.oldestTriagingAt());
            gauges.put("supportCases.investigating", cases.investigating());
            age(gauges, "supportCases.oldestInvestigatingAgeSeconds", cases.oldestInvestigatingAt());
            gauges.put("supportCases.awaitingUnposted", cases.awaitingUnposted());
            age(gauges, "supportCases.oldestUnpostedAgeSeconds", cases.oldestUnpostedAt());

            MarketingPush push = database.marketingPush();
            gauges.put("marketingPush.pending", push.pending());
            gauges.put("marketingPush.claimed", push.claimed());
            gauges.put("marketingPush.claimStale", push.claimStale());

            PollRooms rooms = database.pollRooms();
            gauges.put("pollRooms.due", rooms.due());
            age(gauges, "pollRooms.oldestDueAgeSeconds", rooms.oldestDueAt());

            CalendarConnections calendars = database.calendarConnections();
            gauges.put("calendarConnections.serverConnected", calendars.serverConnected());
            gauges.put("calendarConnections.neverSynced", calendars.neverSynced());
            age(gauges, "calendarConnections.oldestSyncedAgeSeconds", calendars.oldestSyncedAt());

            PendingActions actions = database.pendingActions();
            gauges.put("pendingActions.pending", actions.pending());
            age(gauges, "pendingActions.oldestPendingAgeSeconds", actions.oldestPendingAt());
            gauges.put("pendingActions.running", actions.running());

            IntegrationDisconnects disconnects = database.integrationDisconnects();
            gauges.put("integrationDisconnects.requested", disconnects.requested());
            age(gauges, "integrationDisconnects.oldestRequestedAgeSeconds", disconnects.oldestRequestedAt());
        }
        if (process != null) {
            put(gauges, "process.heapUsedMiB", mebibytes(process.heapUsedBytes()));
            put(gauges, "process.heapMaxMiB", mebibytes(process.heapMaxBytes()));
            put(gauges, "process.gcPauseMaxMillis", process.gcPauseMaxMillis());
            put(gauges, "process.gcPauseTotalMillis", process.gcPauseTotalMillis());
            put(
                    gauges,
                    "process.cpuPermille",
                    process.processCpuUsage() == null ? null : Math.round(process.processCpuUsage() * 1000));
            put(gauges, "process.liveThreads", process.liveThreads());
            put(gauges, "process.dbConnectionsActive", process.dbConnectionsActive());
            put(gauges, "process.dbConnectionsIdle", process.dbConnectionsIdle());
            put(gauges, "process.dbConnectionsPending", process.dbConnectionsPending());
        }
        return gauges;
    }

    private static Long mebibytes(Long bytes) {
        return bytes == null ? null : bytes / (1024 * 1024);
    }

    private static void put(Map<String, Long> gauges, String name, Long value) {
        if (value != null) {
            gauges.put(name, value);
        }
    }

    private void age(Map<String, Long> gauges, String name, Instant oldest) {
        Optional.ofNullable(oldest)
                .map(at -> Math.max(0L, Duration.between(at, capturedAt).toSeconds()))
                .ifPresent(seconds -> gauges.put(name, seconds));
    }
}
