package com.jaeychoi.omnime.domain.admin.queue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

import lombok.RequiredArgsConstructor;

/**
 * 운영 상태판의 큐 목록(VIEWER 이상). 줄을 누르면 그 큐에 무엇이 얼마나 오래 서 있나를 본다 — 오래된 것부터 {@link #LIMIT}줄까지, 상태·시각·사유
 * 열거만. 사용자 글과 오류 글은 싣지 않는다. 감사 로그를 남기지 않는다(내용이 없는 목록이라 남길 것이 없다).
 *
 * <p>"멈춘 것"의 기준은 상태판 수집기와 같은 설정을 쓴다 — 상태판의 숫자와 목록의 표시가 서로 다른 기준으로 갈리지 않게.
 */
@RequiredArgsConstructor
public class ListOpsQueues {

    /** 한 목록의 상한. 상태판에서 열어 보는 목록이라 넘김 없이 이만큼만. */
    public static final int LIMIT = 50;

    /** 실패 사유 분포를 세는 기간. */
    public static final Duration FAILURE_WINDOW = Duration.ofHours(24);

    private final OpsQueueRepository queues;
    private final Clock clock;
    private final Duration interpretationStuckAfter;
    private final Duration marketingClaimTimeout;

    /** @param status 비면 기다리는 것·도는 것 둘 다 */
    public OpsQueuePage<QueuedInterpretationJob> interpretationJobs(InterpretationQueueStatus status) {
        Instant now = clock.instant();
        Set<InterpretationQueueStatus> statuses =
                status == null ? EnumSet.allOf(InterpretationQueueStatus.class) : EnumSet.of(status);
        return OpsQueuePage.of(
                now, LIMIT, queues.interpretationJobs(statuses, now.minus(interpretationStuckAfter), LIMIT + 1));
    }

    public InterpretationFailures interpretationFailures() {
        Instant now = clock.instant();
        Instant since = now.minus(FAILURE_WINDOW);
        OpsQueuePage<FailedInterpretationJob> recent =
                OpsQueuePage.of(now, LIMIT, queues.recentFailures(since, LIMIT + 1));
        return new InterpretationFailures(
                now, since, queues.failureReasons(since), LIMIT, recent.more(), recent.rows());
    }

    /** @param status 비면 기다리는 것·도는 것 둘 다 */
    public OpsQueuePage<QueuedRosterSolveRun> rosterSolveRuns(RosterQueueStatus status) {
        Instant now = clock.instant();
        Set<RosterQueueStatus> statuses = status == null ? EnumSet.allOf(RosterQueueStatus.class) : EnumSet.of(status);
        return OpsQueuePage.of(now, LIMIT, queues.rosterSolveRuns(statuses, now, LIMIT + 1));
    }

    public OpsQueuePage<QueuedSupportCase> supportCases() {
        return OpsQueuePage.of(clock.instant(), LIMIT, queues.supportCases(LIMIT + 1));
    }

    public OpsQueuePage<QueuedMarketingPush> marketingPush() {
        Instant now = clock.instant();
        return OpsQueuePage.of(now, LIMIT, queues.marketingPush(now.minus(marketingClaimTimeout), LIMIT + 1));
    }
}
