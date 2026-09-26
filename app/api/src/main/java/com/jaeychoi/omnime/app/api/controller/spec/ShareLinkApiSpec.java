package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.ShareLinkController.AcceptShareLinkResponse;
import com.jaeychoi.omnime.app.api.controller.ShareLinkController.CreateShareLinkRequest;
import com.jaeychoi.omnime.app.api.controller.ShareLinkController.EditShareLinkRequest;
import com.jaeychoi.omnime.app.api.controller.ShareLinkController.ScheduleSharingResponse;
import com.jaeychoi.omnime.app.api.controller.ShareLinkController.ShareLinkPreviewResponse;
import com.jaeychoi.omnime.app.api.controller.ShareLinkController.ShareLinkResponse;
import com.jaeychoi.omnime.app.api.controller.ShareLinkController.ShareTokenRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Schedule sharing", description = "일정 초대 링크·공유 화면")
public interface ShareLinkApiSpec {

    @Operation(
            summary = "공유 버튼",
            description = "소유자만. 켜진 링크가 있으면 그것(가장 최근에 만든 것)을, 없으면 기본값 — 보기만 가능 · limits.shareDurations"
                    + " 첫 값 · 인원 없음(일정 한도까지) · 이름 없음 · 전부 보여 줌 — 으로 만들어 돌려준다. 여러 번 불러도 링크가 늘지"
                    + " 않는다. 공유 중인 일정 수가 다 찼으면 402 — 앱은 멈출 일정을 고르게 한다.")
    @ApiResponse(responseCode = "200", description = "켜진 링크 또는 새 링크. url을 QR·보내기에 쓴다")
    @ApiResponse(responseCode = "402", description = "공유 중인 일정 수를 넘음 (code SHARED_SCHEDULE_LIMIT)")
    @ApiResponse(responseCode = "403", description = "소유자가 아님 (code SCHEDULE_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 일정이거나 존재하지 않음")
    @ApiResponse(responseCode = "409", description = "외부 캘린더에서 가져온 일정 (code SCHEDULE_READ_ONLY)")
    ShareLinkResponse share(Jwt accessToken, UUID id);

    @Operation(
            summary = "초대 링크 만들기",
            description = "소유자만. 비운 칸은 공유 버튼의 기본값과 같다. role은 limits.shareRoles 중 하나(비우면 VIEWER)."
                    + " duration은 limits.shareDurations 중 하나(비우면 첫 값), untilRevoked=true면 끄기 전까지(limits.untilRevoked일 때만,"
                    + " duration과 함께 보내면 400). seats는 1부터 남은 자리(limits.membersPerSchedule − 함께하는 사람 수)까지."
                    + " label은 보낸 곳의 이름(앞뒤 공백을 떼고 30자까지). hiddenFields는 MEMO·LOCATION·STEPS 중에서(limits.hideFields일"
                    + " 때만). 한도는 소유자 기준이다.")
    @ApiResponse(responseCode = "201", description = "만들었다. url을 보낸다")
    @ApiResponse(
            responseCode = "400",
            description = "고를 수 없는 기간 (code SHARE_LINK_DURATION_NOT_ALLOWED) · 인원이 범위 밖"
                    + " (code SHARE_LINK_SEATS_OUT_OF_RANGE) · 이름이 너무 김 (code SHARE_LINK_LABEL_TOO_LONG) · 기간과 무기한을 함께 보냄"
                    + " (code SHARE_LINK_DURATION_WITH_UNTIL_REVOKED)")
    @ApiResponse(
            responseCode = "402",
            description = "켜 둘 수 있는 링크 수를 넘음 (code SHARE_LINK_LIMIT) · 공유 중인 일정 수를 넘음 (code SHARED_SCHEDULE_LIMIT)"
                    + " · 요금제가 허락하지 않는 옵션 — 권한·가림·무기한 (code SHARE_OPTION_LIMIT)")
    @ApiResponse(responseCode = "403", description = "소유자가 아님 (code SCHEDULE_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 일정이거나 존재하지 않음")
    @ApiResponse(responseCode = "409", description = "외부 캘린더에서 가져온 일정 (code SCHEDULE_READ_ONLY)")
    ResponseEntity<ShareLinkResponse> create(Jwt accessToken, UUID id, CreateShareLinkRequest request);

    @Operation(
            summary = "초대 링크 고치기",
            description = "소유자만. 켜진 링크의 권한·이름·가릴 칸·인원·기간을 바꾼다 — 주소·QR은 그대로다. 보낸 칸만 바뀌고 비운 칸은"
                    + " 그대로다. 기간(duration·untilRevoked)은 지금부터 다시 센다. 인원(seats)은 이 링크로 들어와 함께하는 사람보다 적을 수"
                    + " 없고 그 수 + 일정의 남은 자리까지다. allSeats=true면 일정 한도까지 받는다. 자리·가린 칸은 이제부터 들어오는"
                    + " 사람에게만 적용되고 이미 들어온 사람의 자리와 가린 칸은 바뀌지 않는다.")
    @ApiResponse(responseCode = "200", description = "바꾼 링크")
    @ApiResponse(
            responseCode = "400",
            description = "이름이 너무 김 (code SHARE_LINK_LABEL_TOO_LONG) · 인원이 범위 밖 · 고를 수 없는 기간")
    @ApiResponse(responseCode = "402", description = "요금제가 허락하지 않는 권한·가림·끄기 전까지 (code SHARE_OPTION_LIMIT)")
    @ApiResponse(responseCode = "403", description = "소유자가 아님 (code SCHEDULE_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "일정이나 링크가 없음")
    @ApiResponse(
            responseCode = "410",
            description = "끝난 링크 (code SHARE_LINK_EXPIRED) · 꺼진 링크 (code SHARE_LINK_REVOKED)")
    ShareLinkResponse edit(Jwt accessToken, UUID id, UUID linkId, EditShareLinkRequest request);

    @Operation(summary = "초대 링크 끄기", description = "소유자만. 이미 꺼졌어도 204다. 그 링크로 이미 들어온 사람은 그대로 남는다.")
    @ApiResponse(responseCode = "204", description = "껐다")
    @ApiResponse(responseCode = "403", description = "소유자가 아님 (code SCHEDULE_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "일정이나 링크가 없음")
    ResponseEntity<Void> revoke(Jwt accessToken, UUID id, UUID linkId);

    @Operation(
            summary = "공유 화면",
            description = "소유자는 사람·켜진 링크(url 포함)·한도를, 함께하는 사람은 사람만 본다(links·limits가 null)."
                    + " 한도 숫자는 여기에만 있다 — 앱은 요금제를 모른다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 일정이거나 존재하지 않음")
    ScheduleSharingResponse sharing(Jwt accessToken, UUID id);

    @Operation(
            summary = "초대 링크 열기(미리보기)",
            description = "토큰은 본문으로 받는다(주소에 두면 접근 로그에 남는다). 아무것도 바꾸지 않는다. 메모는 싣지 않고 hasNotes만."
                    + " 이 링크가 가리는 칸은 미리보기에서도 없다(location이 비고 hasNotes가 거짓). 자리가 다 찼어도 200이고 seats로"
                    + " 알린다 — seats.left는 일정의 남은 자리와 링크의 남은 자리 중 작은 것.")
    @ApiResponse(responseCode = "200", description = "미리보기")
    @ApiResponse(responseCode = "404", description = "그런 링크가 없음 — 일정이 지워졌을 때도 (code SHARE_LINK_NOT_FOUND)")
    @ApiResponse(
            responseCode = "410",
            description = "끝난 링크 (code SHARE_LINK_EXPIRED) · 꺼진 링크 (code SHARE_LINK_REVOKED)")
    ShareLinkPreviewResponse resolve(Jwt accessToken, ShareTokenRequest request);

    @Operation(
            summary = "초대 링크로 참여",
            description = "동시에 들어와도 자리를 넘지 않는다(일정 행 잠금). 일정 한도와 링크 인원(seats) 둘 다 맞아야 들어온다."
                    + " 이미 함께하던 사람과 소유자는 200 joined=false — 자리는 그대로다(링크가 권한을 올려 주지 않는다)."
                    + " 새 사람의 카테고리는 비어 있다(카테고리 없음). 링크의 가릴 칸은 이때 그 사람에게 옮겨 적는다.")
    @ApiResponse(responseCode = "200", description = "참여했거나 이미 함께하고 있다")
    @ApiResponse(responseCode = "404", description = "그런 링크가 없음 (code SHARE_LINK_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "일정의 자리나 링크의 인원이 다 참 (code SHARE_SEATS_FULL)")
    @ApiResponse(
            responseCode = "410",
            description = "끝난 링크 (code SHARE_LINK_EXPIRED) · 꺼진 링크 (code SHARE_LINK_REVOKED)")
    AcceptShareLinkResponse accept(Jwt accessToken, ShareTokenRequest request);
}
