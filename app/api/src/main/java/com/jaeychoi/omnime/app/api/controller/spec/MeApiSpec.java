package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.MeController.ChangeNicknameRequest;
import com.jaeychoi.omnime.app.api.controller.MeController.ChangeProfilePhotoRequest;
import com.jaeychoi.omnime.app.api.controller.MeController.ChangeTimezoneRequest;
import com.jaeychoi.omnime.app.api.controller.MeController.MeResponse;
import com.jaeychoi.omnime.app.api.controller.MeController.UsageResponse;
import com.jaeychoi.omnime.app.api.controller.MeController.WithdrawRequest;
import com.jaeychoi.omnime.app.api.controller.PlanResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Me", description = "내 계정 프로필 조회·수정·탈퇴")
public interface MeApiSpec {

    @Operation(
            summary = "내 프로필 조회",
            description =
                    "액세스 토큰의 사용자 id로 프로필과 연결된 소셜 계정을 조회한다." + " profilePhotoUrl은 프로필 사진의 공개 주소로 만료가 없다. 사진이 없으면 비어 있다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    MeResponse me(Jwt accessToken);

    @Operation(
            summary = "내 사용량 조회",
            description = "이번 달 AI 일정 변환 사용량과 지금 붙어 있는 연동 수를 함께 준다."
                    + " 해석 상한은 달마다 초기화되므로 초기화 시각을 함께 주고, 연동 상한은 지금 이 순간의 상태라 초기화가 없다."
                    + " integrationRooms.limit은 연동 하나가 고를 수 있는 대화방 수다. 연동마다 따로 세므로 used가 없다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    UsageResponse usage(Jwt accessToken);

    @Operation(
            summary = "내 요금제",
            description = "지금 요금제(free/plus)와 그 상한, 광고를 보일지, 지금 파는 상품이 있는지(purchasable)를 준다."
                    + " 음성 한 번의 길이·글자 수는 앱이 막는 상한이라 앱이 이 값을 읽어 쓴다."
                    + " source는 이 요금제인 이유(DEFAULT/SUBSCRIPTION/GRANT), expiresAt은 무료면 없다."
                    + " limits.maxRosterMembers·maxRosterPeriodDays·maxRosterMemberDays는 근무표 하나의 크기 상한(설정값,"
                    + " 지금은 요금제와 관계없이 같다)이다. 앱이 근무표 만들기·근무할 멤버 편집에서 미리 막고, 서버도 400으로 막는다."
                    + " limits.maxShiftDaysPerBatch는 개인 근무 여러 날 만들기 한 번에 담는 날 수(설정값, 기본 62)다 — 앱이 미리 막고"
                    + " 서버도 400 SHIFT_BATCH_LIMIT로 막는다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    PlanResponse plan(Jwt accessToken);

    @Operation(
            summary = "닉네임 변경",
            description =
                    "내 닉네임을 바꾼다. 닉네임은 사용자 사이에서 유일하며 대소문자와 유니코드 정규화 차이를 무시하고 비교한다." + " 지금 쓰는 자기 닉네임으로 바꾸는 것은 충돌이 아니다.")
    @ApiResponse(responseCode = "200", description = "변경 성공")
    @ApiResponse(responseCode = "409", description = "다른 사용자가 이미 쓰는 닉네임")
    MeResponse changeNickname(Jwt accessToken, ChangeNicknameRequest request);

    @Operation(
            summary = "시간대 변경",
            description = "내 시간대를 바꾼다. **AI가 \"내일 3시\" 같은 말을 푸는 기준 달력이다.**"
                    + " 가입할 때 기기에서 한 번 받지만 사람은 옮겨 다니므로 앱이 앞으로 나올 때마다 기기 시간대를 보낸다."
                    + " 같은 값이면 아무것도 쓰지 않는다. 값은 IANA 식별자(예: Asia/Seoul)다.")
    @ApiResponse(responseCode = "200", description = "변경 성공")
    @ApiResponse(responseCode = "400", description = "알 수 없는 시간대")
    MeResponse changeTimezone(Jwt accessToken, ChangeTimezoneRequest request);

    @Operation(
            summary = "프로필 사진 넣기·바꾸기",
            description = "POST /v1/assets/upload-url(type PROFILE_PHOTO)로 올린 사진의 objectKey를 내 프로필 사진으로 둔다."
                    + " PROFILE_PHOTO는 공개 버킷(public/<userId>/…)에 올라가고 주소는 만료가 없다."
                    + " 앱은 정사각형 512×512 JPEG로 줄여 올린다. 바꾸면 옛 사진은 서버에서 지운다(사진은 하나만 둔다)."
                    + " 지금 쓰는 사진을 다시 보내면 아무것도 바뀌지 않는다. 사진은 로그인한 누구나 본다 — 멤버·참여자·함께하는 사람 줄의"
                    + " photoUrl. 응답은 GET /v1/me와 같다.")
    @ApiResponse(responseCode = "200", description = "바꿈")
    @ApiResponse(responseCode = "404", description = "내가 올린 프로필 사진(PROFILE_PHOTO)이 아니거나 없는 objectKey")
    MeResponse changeProfilePhoto(Jwt accessToken, ChangeProfilePhotoRequest request);

    @Operation(summary = "프로필 사진 지우기", description = "내 프로필 사진을 빼고 그 사진을 서버에서 지운다. 사진이 없어도 204다.")
    @ApiResponse(responseCode = "204", description = "지움")
    ResponseEntity<Void> deleteProfilePhoto(Jwt accessToken);

    @Operation(
            summary = "회원 탈퇴",
            description =
                    """
                    계정에 탈퇴 표시를 남기고 세션·기기 토큰·연동을 끊는다. 30일 동안은 같은 소셜 계정으로 로그인하면
                    복구할 수 있고(POST /v1/auth/restore), 그동안 같은 소셜 계정으로 새로 가입할 수 없다.
                    탈퇴하는 순간 다른 사람에게 내 프로필 사진이 보이지 않고, 복구하면 다시 보인다.
                    30일이 지나면 계정 정보(소셜 신원·이메일·닉네임·프로필 사진)와 연동 정보, 알림·자동화 설정이 지워진다.
                    일정·메시지 기록은 계정과 분리해 탈퇴 후 3년간 보관한 뒤 계정과 함께 모두 지운다.
                    진행·끝난 모임에 모임장·멤버으로 있으면 탈퇴할 수 없다(409) — 나가거나, 모임장은 넘기거나 모임을 삭제한 뒤에
                    탈퇴한다. 삭제 대기 중인 모임은 막지 않는다. 기다리던 가입 신청은 탈퇴하면 취소된다.

                    본문은 선택이다. 본문 없이 부르면 사유 없이 탈퇴한다(1.11.0 앱). 본문을 보내면 reason이 반드시 있어야 하고
                    (NOT_USING·INCONVENIENT·MISSING_FEATURE·SWITCHING_APP·OTHER), detail은 reason이 OTHER일 때만 남는다 —
                    앞뒤 공백을 걷어 200자까지, 비었으면 없는 것으로 보고, 다른 사유면 버린다. OTHER에 detail이 없어도 된다.
                    사유는 탈퇴가 실제로 됐을 때만 남는다(409로 막히면 남지 않는다).
                    """)
    @ApiResponse(responseCode = "204", description = "탈퇴 성공")
    @ApiResponse(responseCode = "400", description = "본문을 보냈는데 reason이 없거나 알 수 없는 값, 또는 OTHER의 detail이 200자를 넘는다")
    @ApiResponse(
            responseCode = "409",
            description = "모임에 남아 있음 (code WITHDRAWAL_BLOCKED_BY_TEAMS, details[{teamId, name, role, status,"
                    + " memberCount}]). 아무것도 바뀌지 않는다")
    ResponseEntity<Void> withdraw(Jwt accessToken, WithdrawRequest request);
}
