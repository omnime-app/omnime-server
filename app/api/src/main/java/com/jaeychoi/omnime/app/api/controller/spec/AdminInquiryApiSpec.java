package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminInquiryController.AdminInquiryDetailResponse;
import com.jaeychoi.omnime.app.api.controller.AdminInquiryController.AdminInquirySummaryResponse;
import com.jaeychoi.omnime.app.api.controller.AdminInquiryController.AnswerRequest;
import com.jaeychoi.omnime.domain.admin.ops.AdminSupportCase;
import com.jaeychoi.omnime.domain.inquiry.InquiryStatus;
import com.jaeychoi.omnime.support.common.CursorPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminInquiryApiSpec {

    @Operation(
            summary = "문의 목록",
            description =
                    """
                    **본문이 실리지 않는다.** 목록은 "무엇이 밀려 있나"까지만 답한다 — 목록을 여는 것만으로
                    전 문의의 내용이 브라우저에 내려오면 열람 기록이 아무것도 증명하지 못한다.
                    연락처도 없다. 목록에서 답할 일이 없으므로 필요하지 않다.
                    status로 미답변(RECEIVED)만 좁혀 볼 수 있고, 값을 주지 않으면 전부다.
                    한 페이지는 최대 50건이며 그보다 큰 size는 잘린다. 기본은 30건이다.
                    이 조회는 감사 로그를 남기지 않는다 — 페이지를 넘길 때마다 쌓이면 열람 기록이 묻힌다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    CursorPage<AdminInquirySummaryResponse> list(Jwt admin, InquiryStatus status, String cursor, Integer size);

    @Operation(
            summary = "문의 상세",
            description =
                    """
                    **이 조회는 감사 로그(VIEW_INQUIRY)를 남긴다.** 사용자가 직접 쓴 글을 연 순간이기 때문이다.
                    contactEmail은 서버가 가려서 내려보낸다(ja****@gmail.com). 원문을 주는 경로는 없다.
                    answeredByEmail은 관리자 이메일이라 가리지 않는다 — 누가 답했는지를 답해야 한다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    @ApiResponse(responseCode = "404", description = "그런 문의가 없다")
    AdminInquiryDetailResponse detail(Jwt admin, UUID id, HttpServletRequest request);

    @Operation(
            summary = "문의의 운영 건",
            description =
                    """
                    이 문의에 열린 문의·신고 운영 건(문의 하나에 건 하나). 건이 없으면(운영 스위치가 꺼졌던 때의 문의, 없는 문의) 404
                    SUPPORT_CASE_NOT_FOUND — 콘솔은 칸을 그리지 않는다. VIEWER 이상(문의 상세와 같다).
                    칸은 표에 있는 것뿐이다(분류의 확신도는 저장하지 않아 없다) — kind(INQUIRY·REPORT), state(TRIAGING·AUTO_REPLIED·
                    AWAITING·DECIDING·INVESTIGATING·CONFIRMED·DISMISSED), topic, opsReason(Omni의 판단 까닭), proposal(kind SEND_REPLY·RESOLVE,
                    action SUSPEND_USER·HIDE_TEAM·NONE, suspendDays), replyOnConfirm·replyOnDismiss(버튼마다 나갈 글), progressNotes(보낸
                    중간 안내와 보낸 관리자), decision(누른 버튼 CONFIRM·DISMISS·REPLY, 누른 관리자, 때 — 닫히지 않았거나 자동 답이면 null),
                    investigations(조사마다 outcome CONFIRMED·INCONCLUSIVE, guidance 코드, findings와 받치는 근거 번호, gaps, 서버가 번호를
                    매긴 evidence, 남긴 때). 운영 채널의 토큰·메시지 자리는 싣지 않는다. 감사 로그는 남기지 않는다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "정지된 계정")
    @ApiResponse(responseCode = "404", description = "운영 건이 없다(SUPPORT_CASE_NOT_FOUND)")
    AdminSupportCase supportCase(Jwt admin, UUID id);

    @Operation(
            summary = "문의 답변",
            description =
                    """
                    **한 번만 답할 수 있다.** 이미 답한 문의는 409다 — 답변은 사용자에게 이미 나간 글이라,
                    고치면 사용자가 받은 것과 기록에 남은 것이 갈린다.
                    OPERATOR 이상만 답할 수 있다. 감사 로그(ANSWER_INQUIRY)를 남긴다.
                    응답은 답변까지 반영된 문의 상세다.
                    """)
    @ApiResponse(responseCode = "200", description = "답변 완료")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람(VIEWER는 답할 수 없다)")
    @ApiResponse(responseCode = "404", description = "그런 문의가 없다")
    @ApiResponse(responseCode = "409", description = "이미 답한 문의")
    AdminInquiryDetailResponse answer(Jwt admin, UUID id, AnswerRequest request, HttpServletRequest httpRequest);
}
