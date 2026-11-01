package com.jaeychoi.omnime.app.api.controller.spec;

import com.jaeychoi.omnime.app.api.controller.AdminOpsSnapshotController.SnapshotResponse;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsTrend;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminOpsSnapshotApiSpec {

    @Operation(
            summary = "운영 상태판 스냅샷",
            description =
                    """
                    서버 수집기가 주기(기본 30초)마다 만든 마지막 한 장. 이 요청은 Redis·DB 큐를 직접 세지 않는다 — 관리자 수·새로 고침 빈도와
                    무관하게 부하가 같다. redis(대기열 길이·방 묶음·구독 수·정기 작업 잠금), database(큐 표의 상태별 수와 가장 오래 기다린 시각),
                    process(수집한 인스턴스의 힙·GC 멈춤·CPU·스레드·커넥션 풀) 셋이고, 못 읽은 쪽·없는 지표는 null이다. 수집기가 75초 넘게
                    쓰지 않았으면 snapshot이 null이다. 개수와 시각만 있고 회원 정보는 없다. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    SnapshotResponse snapshot();

    @Operation(
            summary = "운영 상태판 추세",
            description =
                    """
                    지난 24시간을 15분 칸으로 — 칸마다 값 이름별 최댓값(스냅샷의 납작한 값: 개수, *AgeSeconds, process.*). 쌓아 둔
                    ops_snapshots만 읽고, 인스턴스마다 1분 동안 같은 답을 낸다. 기록이 없는 칸은 빠진다. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    OpsTrend trend();
}
