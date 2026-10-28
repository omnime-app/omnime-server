package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.InquiryController.InquiryDetailResponse;
import com.jaeychoi.omnime.app.api.controller.InquiryController.InquiryResponse;
import com.jaeychoi.omnime.app.api.controller.InquiryController.InquirySubmitRequest;
import com.jaeychoi.omnime.app.api.controller.InquiryController.InquirySummaryResponse;
import com.jaeychoi.omnime.app.api.controller.InquiryController.UnreadInquiryCountResponse;
import com.jaeychoi.omnime.support.common.CursorPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Inquiry", description = "고객 문의 접수와 문의함. 정지된 계정도 부를 수 있다")
public interface InquiryApiSpec {

    @Operation(summary = "문의 접수", description = "사용자의 문의를 접수한다.")
    @ApiResponse(responseCode = "201", description = "접수 성공")
    ResponseEntity<InquiryResponse> submit(Jwt accessToken, InquirySubmitRequest request);

    @Operation(
            summary = "내 문의 목록(문의함)",
            description =
                    """
                    내가 보낸 문의, 새것부터. 본문과 답변은 싣지 않는다 — 상세에서 읽는다.
                    unreadAnswer는 마지막으로 상세를 연 뒤에 답이나 중간 안내가 온 문의다(이름은 답만 보던 때의 것이다).
                    커서는 (createdAt, id)이고 응답의 nextCursor를 그대로 다시 보낸다. 읽을 수 없는 커서는 첫 페이지다.
                    limit은 기본 20, 최대 50(넘으면 50까지). 1보다 작으면 400.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "limit이 1보다 작다")
    CursorPage<InquirySummaryResponse> list(
            Jwt accessToken,
            @Parameter(description = "앞 페이지의 nextCursor. 비우면 첫 페이지") String cursor,
            @Parameter(description = "한 페이지 크기. 기본 20, 최대 50") Integer limit);

    @Operation(
            summary = "읽지 않은 답 수",
            description = "마지막으로 상세를 연 뒤에 답이나 중간 안내가 온 내 문의 수. 문의함 버튼과 설정의 문의하기 줄에 점을 켤지 정한다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    UnreadInquiryCountResponse unreadCount(Jwt accessToken);

    @Operation(
            summary = "내 문의 상세",
            description =
                    """
                    내 문의 하나와 그 답, 답 전에 받은 중간 안내(notes, 오래된 것부터). 열면 그때까지 온 답과 안내를 읽은 것으로
                    적는다(읽지 않은 답 수에서 빠진다) — 답이 오기 전에 열어도 적고, 그 뒤에 온 안내나 답은 다시 읽지 않은 것이다.
                    answeredDirectly는 사람을 거치지 않고 바로 답한 것이다(답이 없으면 false).
                    답한 관리자·안내를 보낸 관리자와 답장 받을 이메일은 싣지 않는다. 남의 문의와 없는 문의는 구분하지 않고 404다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "그런 문의가 없거나 내 문의가 아니다")
    InquiryDetailResponse detail(Jwt accessToken, UUID id);
}
