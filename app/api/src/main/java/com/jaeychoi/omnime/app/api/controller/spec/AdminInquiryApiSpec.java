package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminInquiryController.AdminInquiryDetailResponse;
import com.jaeychoi.omnime.app.api.controller.AdminInquiryController.AdminInquirySummaryResponse;
import com.jaeychoi.omnime.app.api.controller.AdminInquiryController.AnswerRequest;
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
