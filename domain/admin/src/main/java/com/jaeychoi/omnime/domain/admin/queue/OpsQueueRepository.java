package com.jaeychoi.omnime.domain.admin.queue;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * 운영 상태판에서 줄을 누르면 보는 큐 목록. <b>조건과 차례마다 그것을 받치는 부분 색인이 있다</b> — 색인이 든 "아직 안 끝난 것"이나 "최근 것"만
 * 읽어 표가 쌓여도 조회는 그만큼만 일한다. 모두 {@code limit}줄까지만 돌려준다(호출자는 한 줄 더 달라고 해서 "더 있나"를 안다).
 */
public interface OpsQueueRepository {

    /** 기다리거나 도는 해석 잡, 기다리기 시작한 차례. */
    List<QueuedInterpretationJob> interpretationJobs(
            Set<InterpretationQueueStatus> statuses, Instant stuckBefore, int limit);

    /** 이때부터 빈손으로 끝난 해석 잡의 상태·사유별 수, 많은 차례. */
    List<FailureReasonCount> failureReasons(Instant since);

    /** 이때부터 빈손으로 끝난 해석 잡, 최근에 끝난 차례. */
    List<FailedInterpretationJob> recentFailures(Instant since, int limit);

    /** 기다리거나 도는 근무표 계산, 기다리기 시작한 차례. */
    List<QueuedRosterSolveRun> rosterSolveRuns(Set<RosterQueueStatus> statuses, Instant now, int limit);

    /** 분류 중·조사 중·운영 채널에 아직 못 올린 문의·신고 건, 만든 차례. */
    List<QueuedSupportCase> supportCases(int limit);

    /** 받는 사람이 남은 마케팅 푸시, 만든 차례. */
    List<QueuedMarketingPush> marketingPush(Instant claimStaleBefore, int limit);
}
