package com.jaeychoi.omnime.app.api.controller.spec;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminMarketingPushController.MarketingAudienceResponse;
import com.jaeychoi.omnime.app.api.controller.AdminMarketingPushController.MarketingPushAcceptedResponse;
import com.jaeychoi.omnime.app.api.controller.AdminMarketingPushController.MarketingPushResponse;
import com.jaeychoi.omnime.app.api.controller.AdminMarketingPushController.MarketingPushSendRequest;
import com.jaeychoi.omnime.support.common.CursorPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminMarketingPushApiSpec {

    @Operation(
            summary = "광고성 푸시 받는 사람 수",
            description =
                    """
                    지금 보내면 받을 사람 수와 시험 계정 수. **사람 목록은 주지 않는다** — 대상은 서버가 정한다.
                    recipients는 수신 동의 + 마케팅 푸시 켬 + APNs 기기 있음 + 시험 계정 아님 + 자기 시간대가 야간
                    (21:00~08:00) 아님. testRecipients는 같은 조건의 시험 계정(users.is_test)이다 — 동의하지 않은 시험
                    계정은 세지 않는다. sendableNow는 Asia/Seoul 기준 야간이면 false다. 입력 상한(제목 40자·본문 120자,
                    코드 포인트 기준)도 함께 준다. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    MarketingAudienceResponse audience(Jwt admin);

    @Operation(
            summary = "광고성 푸시 보내기",
            description =
                    """
                    **접수만 하고 202로 돌아온다.** 실제 발송은 서버가 뒤에서 나눠 한다(보낸 기록의 status로 본다).
                    제목 앞에 "(광고) ", 본문 끝에 "\\n수신거부: 설정 › 알림"을 서버가 붙인다 — 지울 수 없다.
                    test=true면 동의한 시험 계정에게만, false면 시험 계정을 뺀 동의한 사람에게 보낸다.
                    confirmCount는 운영자가 확인한 받는 사람 수로, 지금 센 수(시험이면 testRecipients)와 같아야 한다.
                    **같은 idempotencyKey로 다시 보내면 처음 접수한 캠페인을 돌려주고 다시 보내지 않는다** — 그때는 야간·
                    수 확인을 다시 하지 않는다. 누르면 앱이 열리기만 한다(payload type=marketing, campaignId).
                    OPERATOR 이상. 감사 로그(SEND_MARKETING_PUSH, detail에 test·targeted)를 남긴다.
                    400 code: TITLE_BLANK · TITLE_TOO_LONG · BODY_BLANK · BODY_TOO_LONG · IDEMPOTENCY_KEY_BLANK ·
                    IDEMPOTENCY_KEY_TOO_LONG. 409 code: QUIET_HOURS(Asia/Seoul 21:00~08:00) · NO_RECIPIENTS ·
                    AUDIENCE_CHANGED(details[0].recipients에 지금 수).
                    """)
    @ApiResponse(responseCode = "202", description = "접수됨. id와 status(SENDING)")
    @ApiResponse(responseCode = "400", description = "제목·본문·열쇠가 비었거나 김. code로 가른다")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람(VIEWER는 보낼 수 없다)")
    @ApiResponse(responseCode = "409", description = "야간이거나 받을 사람이 없거나 받는 사람 수가 바뀜. code로 가른다")
    ResponseEntity<MarketingPushAcceptedResponse> send(
            Jwt admin, MarketingPushSendRequest request, HttpServletRequest httpRequest);

    @Operation(
            summary = "광고성 푸시 보낸 기록",
            description =
                    """
                    새것부터 커서로 넘긴다. 한 페이지 최대 50건, 기본 20건. totalElements를 늘 채운다.
                    title·body는 입력한 그대로, finalTitle·finalBody는 실제로 나간 문구다.
                    status는 SENDING(아직 보내는 중) · DONE · FAILED(모두 시도했는데 한 사람에게도 닿지 않음).
                    delivered는 APNs가 받은 사람 수(사용자가 봤는지는 아님), failed는 어느 기기도 받지 않은 사람,
                    skipped는 접수 뒤 동의를 끄거나 자기 시간대가 야간이 되어 보내지 않은 사람이다.
                    requestedByEmail은 가린 값이다. VIEWER 이상. 기록은 지우지 않는다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "size가 1보다 작음")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    CursorPage<MarketingPushResponse> list(Jwt admin, String cursor, Integer size);
}
