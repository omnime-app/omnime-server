package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.ReportController.ReportRequest;
import com.jaeychoi.omnime.app.api.controller.ReportController.ReportResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Reports", description = "신고")
public interface ReportApiSpec {

    @Operation(
            summary = "신고하기",
            description =
                    """
                    모임(TEAM)·사용자(USER)·모임 일정(TEAM_SCHEDULE, 공유 일정 포함)·일정 조율(TIME_POLL)을 신고한다. 내가 볼 수 있는
                    것만 신고할 수 있다 — 모임은 멤버·가입 신청 중이거나 초대 미리보기(inviteToken 또는 inviteCode를 함께 보낸다),
                    사용자는 같은 모임·일정·조율에서 마주쳤거나 내가 차단한 사람이거나 그 사람이 모임장인 초대를 열었을 때, 일정·조율은
                    상세를 열 수 있을 때. 나 자신·내 모임·내가 만든 일정·조율은 신고할 수 없다. 같은 대상을 24시간 안에 다시 신고하면
                    새로 접수하지 않고 처음 신고를 200(merged=true)으로 돌려준다 — 운영팀이 처리를 끝낸 신고에는 묶지 않고 새로 접수한다. 신고한 사실은 상대에게 알리지 않는다. 운영팀이 처리하면
                    "신고를 처리했어요" 푸시가 간다(무엇을 했는지는 말하지 않는다). 차단은 따로(POST /v1/me/blocks) 부른다.
                    """)
    @ApiResponse(responseCode = "201", description = "접수함")
    @ApiResponse(responseCode = "200", description = "24시간 안에 같은 대상을 이미 신고했고 아직 처리 전이다(merged=true)")
    @ApiResponse(responseCode = "400", description = "내 것이다(REPORT_TARGET_OWN)이거나 본문이 틀렸다")
    @ApiResponse(responseCode = "404", description = "없거나 볼 수 없는 대상(REPORT_TARGET_NOT_FOUND)")
    ResponseEntity<ReportResponse> submit(Jwt accessToken, ReportRequest request);
}
