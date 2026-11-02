package com.jaeychoi.omnime.app.api.controller.spec;

import com.jaeychoi.omnime.domain.admin.queue.InterpretationFailures;
import com.jaeychoi.omnime.domain.admin.queue.InterpretationQueueStatus;
import com.jaeychoi.omnime.domain.admin.queue.OpsQueuePage;
import com.jaeychoi.omnime.domain.admin.queue.QueuedInterpretationJob;
import com.jaeychoi.omnime.domain.admin.queue.QueuedMarketingPush;
import com.jaeychoi.omnime.domain.admin.queue.QueuedRosterSolveRun;
import com.jaeychoi.omnime.domain.admin.queue.QueuedSupportCase;
import com.jaeychoi.omnime.domain.admin.queue.RosterQueueStatus;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminOpsQueueApiSpec {

    @Operation(
            summary = "큐 목록 — 해석 잡",
            description =
                    """
                    기다리는(PENDING)·도는(RUNNING) 해석 잡, 기다리기 시작한 차례(queuedAt 오름)로 50줄까지. status로 하나만 볼 수 있다.
                    줄마다 id·userId·status·inputSource·purpose·queuedAt·startedAt·attempts·retryDepth와 stuck(상태판과 같은 기준보다 오래
                    도는 중). 메시지·사진·오류 글은 싣지 않는다. more=true면 50줄 밖에 더 있다. readAt과 시각으로 기다린 시간을 센다. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "모르는 status")
    OpsQueuePage<QueuedInterpretationJob> interpretationJobs(InterpretationQueueStatus status);

    @Operation(
            summary = "큐 목록 — 해석 잡 실패 사유",
            description =
                    """
                    지난 24시간(since부터) 빈손으로 끝난 해석 잡. reasons는 status(NO_SCHEDULE·FAILED)·failureReason(InterpretationFailureReason,
                    옛 잡은 null)별 수로 많은 차례, recent는 최근에 끝난 차례로 50줄까지(id·userId·status·failureReason·inputSource·purpose·
                    queuedAt·finishedAt·attempts). 오류 글(last_error)은 싣지 않는다. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    InterpretationFailures interpretationFailures();

    @Operation(
            summary = "큐 목록 — 근무표 계산",
            description =
                    """
                    기다리는(QUEUED)·도는(RUNNING) 근무표 계산, queuedAt 오름으로 50줄까지. status로 하나만 볼 수 있다. 줄마다 id·rosterId·
                    kind(FULL·FILL·WHAT_IF)·status·triggeredBy·queuedAt·startedAt·leaseUntil·attempts·timeLimitSeconds와 leaseExpired(도는
                    중인데 기한이 지남). 실패 글은 싣지 않는다. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "모르는 status")
    OpsQueuePage<QueuedRosterSolveRun> rosterSolveRuns(RosterQueueStatus status);

    @Operation(
            summary = "큐 목록 — 문의·신고 처리",
            description =
                    """
                    에이전트가 분류 중(lane TRIAGING)·조사 중(INVESTIGATING)이거나 운영 채널에 아직 올리지 않은(UNPOSTED — AWAITING인데 게시를
                    시도하지 않음) 운영 건, 만든 차례로 50줄까지. 줄마다 id·lane·kind·state·topic·ownerId·createdAt·triageStartedAt·
                    triageAttempts·investigationStartedAt. 판단 까닭·초안은 싣지 않는다 — 내용은 처리함 상세에서. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    OpsQueuePage<QueuedSupportCase> supportCases();

    @Operation(
            summary = "큐 목록 — 마케팅 푸시",
            description =
                    """
                    받는 사람이 남은 마케팅 푸시, 보내기(캠페인)마다 한 줄로 만든 차례(campaignCreatedAt 오름) 50줄까지. 줄마다 campaignId·
                    campaignStatus·test·pending(아직 안 집음)·claimed(집고 안 끝남)·claimStale(상태판과 같은 기준보다 오래 쥠)·oldestClaimedAt.
                    받는 사람 한 명씩은 싣지 않는다. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    OpsQueuePage<QueuedMarketingPush> marketingPush();
}
