package com.jaeychoi.omnime.app.api.controller.spec;

import com.jaeychoi.omnime.domain.admin.worker.WorkerBoard;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminOpsWorkerApiSpec {

    @Operation(
            summary = "워커 표",
            description =
                    """
                    이 서버가 아는 워커 전부(정기 작업 → 상주 워커, 이름 차례)와 그 마지막 기록. 이름은 <클래스>.<메서드>(정기 작업),
                    <클래스>.loop·UserEventStreams.heartbeat(루프), InboundStream.<제공자 키>(상시 연결)다. 기록이 아직 없으면
                    recorded=false이고 기록 칸이 전부 null이다 — 콘솔은 "기록 시작 전"으로 둔다. 지금은 없는 워커의 옛 줄은 running=false로 뒤에 붙는다.
                    정기 작업은 startedAt·finishedAt·outcome(OK·FAILED·SKIPPED_LOCK)·processed(워커가 알릴 때만)·errorSummary(예외 클래스 +
                    고정 글, 메시지는 싣지 않음), 상주 워커는 heartbeatAt(루프가 마지막으로 돈 때, 30초마다 덮어씀)·restartCount(이 프로세스에서),
                    상시 연결은 connectionState·lastReadyAt·lastResumedAt도 있다. recentFailures는 최근 7일 실패 3개까지. readAt과 비교해 묵은
                    정도를 본다. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    WorkerBoard list();
}
