package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.ReportController.ReportDetailResponse;
import com.jaeychoi.omnime.app.api.controller.ReportController.ReportRequest;
import com.jaeychoi.omnime.app.api.controller.ReportController.ReportResponse;
import com.jaeychoi.omnime.app.api.controller.ReportController.ReportSummaryResponse;
import com.jaeychoi.omnime.app.api.controller.ReportController.UnreadReportCountResponse;
import com.jaeychoi.omnime.support.common.CursorPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Reports", description = "신고와 내 신고 보기(문의·신고함)")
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

    @Operation(
            summary = "내 신고 목록(문의·신고함)",
            description =
                    """
                    내가 한 신고, 새것부터. 무엇을 신고했는지는 종류(targetType)만 싣는다 — 대상 id·이름은 없다.
                    status는 RECEIVED(처리 전)·ANSWERED(처리함) 둘뿐이다. 어떻게 처리했는지(정지·숨김·문제 없음)는 알리지 않는다.
                    answeredAt은 처리한 때(처리 전이면 null). unread는 마지막으로 상세를 연 뒤에 처리되었거나 중간 안내가 온 신고다.
                    커서는 (createdAt, id)이고 응답의 nextCursor를 그대로 다시 보낸다. 읽을 수 없는 커서는 첫 페이지다.
                    limit은 기본 20, 최대 50(넘으면 50까지). 1보다 작으면 400.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "limit이 1보다 작다")
    CursorPage<ReportSummaryResponse> list(
            Jwt accessToken,
            @Parameter(description = "앞 페이지의 nextCursor. 비우면 첫 페이지") String cursor,
            @Parameter(description = "한 페이지 크기. 기본 20, 최대 50") Integer limit);

    @Operation(summary = "읽지 않은 신고 수", description = "마지막으로 상세를 연 뒤에 처리되었거나 중간 안내가 온 내 신고 수. 문의·신고함에 점을 켤지 정한다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    UnreadReportCountResponse unreadCount(Jwt accessToken);

    @Operation(
            summary = "내 신고 상세",
            description =
                    """
                    내 신고 하나와 처리 전에 받은 중간 안내(notes, 오래된 것부터), 처리하며 남긴 말(answer, 처리 전이면 null).
                    열면 그때까지 온 안내와 처리 결과를 읽은 것으로 적는다 — 그 뒤에 온 것은 다시 읽지 않은 것이다.
                    대상 id·이름, 처리한 조치, 처리한 운영자는 싣지 않는다. 남의 신고와 없는 신고는 구분하지 않고 404다.
                    푸시 report_progress·report_resolved의 data.reportId가 이 id다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "그런 신고가 없거나 내 신고가 아니다")
    ReportDetailResponse detail(Jwt accessToken, UUID id);
}
