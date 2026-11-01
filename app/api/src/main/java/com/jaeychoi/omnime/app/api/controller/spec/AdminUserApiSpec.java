package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminUserController.AdminUserDetailResponse;
import com.jaeychoi.omnime.app.api.controller.AdminUserController.AdminUserSummaryResponse;
import com.jaeychoi.omnime.app.api.controller.AdminUserController.AdminUserUsageResponse;
import com.jaeychoi.omnime.app.api.controller.AdminUserController.SuspendRequest;
import com.jaeychoi.omnime.domain.admin.activity.UserActivity;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserStatusFilter;
import com.jaeychoi.omnime.domain.admin.suspension.AdminUserSuspension;
import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.PageResult;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminUserApiSpec {

    @Operation(
            summary = "회원 목록",
            description =
                    """
                    닉네임으로만 좁힌다. 이메일로 찾지 않는 이유는 검색어 자체가 원문 유출 경로가 되기 때문이다.
                    이메일은 서버가 가려서 내려보내고(ja****@gmail.com), 원문을 주는 경로는 없다.
                    lastActiveAt은 앱이 보낸 계측 이벤트를 서버가 마지막으로 받은 시각이다. 동기화·자동 모드로 바뀐 일정은 활동이 아니다.
                    페이지 번호(page, 0부터)로 넘긴다. 한 페이지는 기본 20건, 최대 50건이며 그보다 큰 size는 잘린다. 내보내기 경로는 없다.
                    status로 거른다: ALL(기본, 탈퇴한 회원까지 전부 — 이 인자가 생기기 전과 같다) · ACTIVE(탈퇴 안 함, 정지 포함) ·
                    WITHDRAWN(탈퇴, 유예 중·익명화됨 모두). 줄마다 status(ACTIVE·WITHDRAWN)·withdrawnAt(탈퇴 시각)·anonymized(유예 30일
                    뒤 익명화됨)가 붙는다. 익명화된 회원의 nickname은 익명화가 바꿔 둔 자리표시 글이다(이메일은 원래 비어 있다).
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "page가 음수이거나 size가 1보다 작거나 status가 셋 밖")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    PageResult<AdminUserSummaryResponse> list(String q, AdminUserStatusFilter status, int page, Integer size);

    @Operation(
            summary = "회원 상세",
            description =
                    """
                    **이 조회는 감사 로그(VIEW_USER)를 남긴다.** 남의 개인정보를 연 순간이기 때문이다.
                    목록 조회는 남기지 않는다 — 페이지를 넘길 때마다 쌓이면 정작 열람 기록이 묻힌다.
                    등급은 토큰이 아니라 요청마다 다시 읽은 계정에서 판단한다.
                    usage는 이번 달 AI 일정 변환 사용량으로, 앱의 사용량 화면과 같은 셈이다.
                    탈퇴 유예 중인 회원이면 셀 수 없어 비어 있다.
                    withdrawalFeedback은 가장 최근 탈퇴 사유 {id, reason, hasDetail, withdrawnAt, restoredAt}이고, 사유 없이 탈퇴했거나
                    탈퇴한 적이 없으면 비어 있다. "기타"의 글은 싣지 않는다 — GET /admin/v1/withdrawal-feedback/{id}로 읽는다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    @ApiResponse(responseCode = "404", description = "그런 회원이 없다. 탈퇴한 회원도 여기로 온다")
    AdminUserDetailResponse detail(Jwt admin, UUID id, HttpServletRequest request);

    @Operation(
            summary = "회원 최근 활동",
            description =
                    """
                    요청(request)·캘린더 등록(registration)·거절(rejection)·설정(setting)을 새것부터 한 줄로 섞는다. 줄마다
                    [at, kind, summary, subject, detail]이고 summary는 한 줄 요약("요청 · 사진 → 일정 2개 발견 → 2개 등록")이다.
                    요청은 보낸 방식(subject)과 결과(detail: found·no_schedule·failed·held·answered·in_progress), 등록은 조치(subject:
                    CREATE·UPDATE…·MANUAL)와 방식(detail: tapped·automatic·edited·manual), 설정은 automation(마지막으로 바꾼 한 번,
                    detail=모드)·calendar_import·integration(detail=제공자)이다. 사용자가 쓴 글은 싣지 않는다.
                    cursor는 앞 페이지의 nextCursor이고 읽을 수 없으면 첫 페이지다. 한 페이지는 기본 20건, 최대 50건이다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "size가 1보다 작음")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    @ApiResponse(responseCode = "404", description = "그런 회원이 없다. 탈퇴한 회원도 여기로 온다")
    CursorPage<UserActivity> activity(UUID id, String cursor, Integer size);

    @Operation(
            summary = "회원 이번 달 사용량 초기화",
            description =
                    """
                    이번 달 AI 일정 변환 사용량을 0으로 되돌리고, 초기화 뒤의 사용량을 돌려준다.
                    해석 잡 기록은 지우지 않는다. 한도를 세는 구간의 시작만 지금으로 당기므로 상한 판정과 앱의
                    사용량 화면(GET /v1/me/usage)이 함께 바뀌고, 다음 자동 초기화 시각(resetsAt)은 그대로다.
                    **이 요청은 감사 로그(RESET_USER_USAGE)를 남긴다.** OPERATOR 이상만 할 수 있다.
                    """)
    @ApiResponse(responseCode = "200", description = "초기화 뒤의 사용량")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람(VIEWER)")
    @ApiResponse(responseCode = "404", description = "그런 회원이 없거나 탈퇴한 회원")
    AdminUserUsageResponse resetUsage(Jwt admin, UUID id, HttpServletRequest request);

    @Operation(
            summary = "사용자 정지",
            description =
                    """
                    정지를 건다(이미 걸려 있으면 새 값으로 갈아 끼운다). until을 비우면 운영자가 풀 때까지다. reason은 필수(500자까지)이고
                    사용자에게 보이지 않는다. 정지된 사람의 모든 요청(/v1/)은 403 ACCOUNT_SUSPENDED이고(탈퇴·로그아웃·문의만 열려 있다)
                    푸시도 가지 않는다. 쓴 글·일정은 지우지 않는다. 응답은 지금의 정지. OPERATOR 이상, 감사 로그(SUSPEND_USER).
                    """)
    @ApiResponse(responseCode = "200", description = "정지함")
    @ApiResponse(responseCode = "400", description = "까닭이 비었거나 길거나, until이 지금보다 앞이다(SUSPENSION_INVALID)")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    @ApiResponse(responseCode = "404", description = "없거나 탈퇴한 회원")
    AdminUserSuspension suspend(Jwt admin, UUID id, SuspendRequest request, HttpServletRequest httpRequest);

    @Operation(
            summary = "사용자 정지 풀기",
            description = "걸려 있지 않아도 204다. 실제로 풀었을 때만 감사 로그(UNSUSPEND_USER)를 남긴다. OPERATOR 이상.")
    @ApiResponse(responseCode = "204", description = "풀었거나 이미 풀려 있다")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    ResponseEntity<Void> unsuspend(Jwt admin, UUID id, HttpServletRequest httpRequest);
}
