package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.BlockController.BlockPreviewResponse;
import com.jaeychoi.omnime.app.api.controller.BlockController.BlockRequest;
import com.jaeychoi.omnime.app.api.controller.BlockController.BlockedUserResponse;
import com.jaeychoi.omnime.app.api.controller.BlockController.BlockedUsersResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Blocks", description = "사용자 차단")
public interface BlockApiSpec {

    @Operation(
            summary = "차단한 사용자 목록",
            description =
                    """
                    설정 › 차단한 사용자. 내가 차단한 사람만, 최근에 차단한 차례다. 나를 차단한 사람은 알려 주지 않는다.
                    비어 있으면 앱은 "차단한 사용자가 없어요"를 보인다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    BlockedUsersResponse list(Jwt accessToken);

    @Operation(
            summary = "차단 확인 시트",
            description =
                    """
                    차단하기 전에 보여 줄 것. 바꾸지 않는다. teamsToKickFrom(내가 모임장·상대가 멤버, M1), teamsToLeave(상대가 모임장·
                    내가 멤버, M2), theirEvents(상대가 만들고 내가 참석 확정한 앞으로의 일정 — 고르면 참석 취소, S1), myEvents(내가
                    만들고 상대가 참석 확정한 앞으로의 일정 — 고르면 상대를 뺌, S2). 일정은 모임 일정과 공유 일정을 같은 규칙으로
                    싣는다(S7). "앞으로"는 아직 시작하지 않은 것이고 반복은 한 줄(remainingCount = 남은 회차, 끝없으면 null)이다.
                    확정 전인 것(참여 요청·신청 대기, 진행 중 일정 조율)은 싣지 않는다 — 차단하면 묻지 않고 빠진다. 다음 회차가 이른 차례.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "나 자신이다(BLOCK_SELF)")
    @ApiResponse(responseCode = "404", description = "없거나 탈퇴한 사람(USER_NOT_FOUND)")
    BlockPreviewResponse preview(Jwt accessToken, UUID userId);

    @Operation(
            summary = "차단하기",
            description =
                    """
                    한 번에(한 트랜잭션): 차단을 적고, 고른 것만 정리하고(내보내기·나가기·참석 취소·빼기), 묻지 않는 정리를 한다 — 둘
                    사이의 기다리는 가입 신청(M4, 양쪽), 모임 일정 참여 요청·신청(S1′·S2′), 둘 중 누가 만든 진행 중 일정 조율의 서로의
                    응답(T1·T2). 고른 id는 모두 시트에 있던 것이어야 한다(하나라도 밖이면 아무것도 하지 않고 400). 고르지 않은 확정
                    일정은 그대로 남고 둘에게 보이며 서로 이름만 빠진다. 상대에게는 어떤 알림도 가지 않는다. 내가 모임장인 모임에서
                    나가기는 고를 수 없다(모임장은 멤버가 남아 있으면 나갈 수 없다) — 내가 만든 일정은 가장 먼저 참여한 사람에게 저절로
                    넘어간다. 이미 차단한 사람이면 차단 시각은 그대로 두고 고른 정리만 한다.
                    """)
    @ApiResponse(responseCode = "201", description = "차단함")
    @ApiResponse(responseCode = "400", description = "나 자신(BLOCK_SELF)이거나 시트에 없던 것을 골랐다(BLOCK_CHOICE_INVALID)")
    @ApiResponse(responseCode = "404", description = "없거나 탈퇴한 사람(USER_NOT_FOUND)")
    ResponseEntity<BlockedUserResponse> block(Jwt accessToken, BlockRequest request);

    @Operation(
            summary = "차단 풀기",
            description =
                    """
                    앞으로의 일정·조율이 다시 서로 보인다. 차단할 때 빠졌던 참석·응답·신청·멤버 자격·공유는 되돌리지 않는다(U1).
                    상대에게 알리지 않는다(U2). 차단하지 않은 사람이어도 204다.
                    """)
    @ApiResponse(responseCode = "204", description = "풀었거나 원래 차단하지 않았다")
    ResponseEntity<Void> unblock(Jwt accessToken, UUID userId);
}
