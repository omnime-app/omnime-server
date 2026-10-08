package com.jaeychoi.omnime.app.api.controller.spec;

import java.time.Instant;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminReportController.ResolveRequest;
import com.jaeychoi.omnime.app.api.controller.AdminReportController.ResolveResponse;
import com.jaeychoi.omnime.domain.admin.report.AdminReportDetail;
import com.jaeychoi.omnime.domain.admin.report.AdminReportOriginal;
import com.jaeychoi.omnime.domain.admin.report.AdminReportPage;
import com.jaeychoi.omnime.domain.admin.report.ModerationStats;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminReportApiSpec {

    @Operation(
            summary = "신고함 목록",
            description =
                    """
                    신고 한 건이 한 줄이다. status(PENDING·ACTIONED·DISMISSED)로 좁히고, 처리 대기는 오래 기다린 차례·그 밖은 최근 차례.
                    줄마다 같은 대상의 처리 대기·전체 신고 수(sameTargetPending·sameTargetTotal), 기다린 초(waitingSeconds — 처리 대기는
                    지금까지, 처리한 것은 처리까지). 대상의 이름·제목·닉네임은 가려서(maskedTarget "●●●●") 준다. pendingCount·
                    pendingTargets는 필터와 무관한 전체 처리 대기 수다(메뉴의 "처리 대기 N"). page 0부터, size 기본 20·최대 50. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "모르는 status")
    AdminReportPage list(Jwt admin, String status, int page, Integer size);

    @Operation(
            summary = "신고 상세",
            description =
                    """
                    이 신고와 같은 대상의 신고 모음 — 사유별 수, 신고한 사람 수, 책임자(subjectUserId — 사용자 신고는 그 사람, 모임은 모임장,
                    일정·조율은 만든 사람)의 가입일·모임 수, 대상이 속한 모임(teamId, 모임 숨김의 대상). 대상은 가려서 준다. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "그런 신고가 없다(REPORT_NOT_FOUND)")
    AdminReportDetail detail(Jwt admin, UUID id);

    @Operation(
            summary = "신고 대상 원문 보기",
            description =
                    """
                    fields — 모임 name·description, 사용자 nickname, 모임 일정 title·location·description, 일정 조율 title·location·notes.
                    대상이 사라졌으면 비어 있다. OPERATOR 이상, 감사 로그(VIEW_REPORT_ORIGINAL)를 남긴다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "VIEWER는 볼 수 없다")
    @ApiResponse(responseCode = "404", description = "그런 신고가 없다")
    AdminReportOriginal original(Jwt admin, UUID id, HttpServletRequest request);

    @Operation(
            summary = "신고 처리",
            description =
                    """
                    action — SUSPEND_USER(책임자를 정지, suspendUntil을 비우면 풀 때까지), HIDE_TEAM(대상이 속한 모임을 숨김 — 모임이 없는
                    대상이면 400 REPORT_NO_TEAM), NONE(문제 없음으로 닫기). 한 트랜잭션에서 조치하고 같은 대상의 처리 대기 신고를 모두 닫는다
                    (조치면 ACTIONED, NONE이면 DISMISSED). 커밋 뒤 신고한 사람마다 한 번 "신고를 처리했어요." 푸시 — 무엇을 했는지는
                    말하지 않는다. 이미 처리한 신고는 409 REPORT_ALREADY_RESOLVED(알림도 다시 가지 않는다). OPERATOR 이상, 감사 로그
                    RESOLVE_REPORT(+ 조치의 SUSPEND_USER·HIDE_TEAM).
                    """)
    @ApiResponse(responseCode = "200", description = "처리함 — closed(닫은 수)와 처리 뒤의 상세")
    @ApiResponse(
            responseCode = "400",
            description = "모임이 없는 대상에 HIDE_TEAM(REPORT_NO_TEAM), 정지 기한이 지났음(SUSPENSION_INVALID)")
    @ApiResponse(responseCode = "404", description = "그런 신고가 없거나 책임자가 탈퇴했다")
    @ApiResponse(responseCode = "409", description = "이미 처리한 신고(REPORT_ALREADY_RESOLVED)")
    ResolveResponse resolve(Jwt admin, UUID id, ResolveRequest request, HttpServletRequest httpRequest);

    @Operation(
            summary = "신고·차단 현황",
            description =
                    """
                    기간(from 이상 to 미만, 주지 않으면 최근 7일) 안에 접수한 신고의 대상별·사유별 수, 기간 안에 처리한 신고 수와 걸린 시간
                    분포(under_1h·1_6h·6_24h·1_3d·over_3d)·24시간 안 처리 비율(처리 목표, 처리한 것이 없으면 null), 지금 처리 대기와 그중
                    24시간을 넘긴 것, 기간 안에 생긴 차단과 지금 남아 있는 차단 수. 서버 표에서 센다. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간이 거꾸로이거나 92일을 넘는다")
    ModerationStats stats(Jwt admin, Instant from, Instant to);
}
