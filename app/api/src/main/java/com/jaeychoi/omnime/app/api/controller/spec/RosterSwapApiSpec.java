package com.jaeychoi.omnime.app.api.controller.spec;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.RosterSwapController.ApproveRequest;
import com.jaeychoi.omnime.app.api.controller.RosterSwapController.RosterSwapResponse;
import com.jaeychoi.omnime.app.api.controller.RosterSwapController.SwapCandidatesResponse;
import com.jaeychoi.omnime.app.api.controller.RosterSwapController.SwapRequest;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(
        name = "Roster swaps",
        description = "근무 바꾸기 — 게시된 근무표에서 멤버가 자기 근무를 맞교환(SWAP)하거나 그날 쉬는 동료에게 넘긴다(GIVE)."
                + " 대신할 사람 찾기(OPEN_CALL)는 다음 단계다(후보만 미리 셀 수 있다)."
                + " 상태: PENDING_ACCEPT --accept--> PENDING_APPROVAL --approve--> APPLIED. 모임장 승인을 끈 근무표(요청을 만들 때의"
                + " rules.swap.ownerApproval)이거나 모임장이 두 사람 중 하나면 accept가 바로 APPLIED다. 닫힘: DECLINED(상대 거절) ·"
                + " REJECTED(모임장 거절) · CANCELLED · EXPIRED(마감) · STALE(근무표가 바뀌었거나 사람이 떠남 — \"근무표가 바뀌어 근무"
                + " 바꾸기가 닫혔어요.\"). 닫힌 요청도 남는다. 한 근무에 열린 요청 하나."
                + " 마감 = 걸린 칸 중 가장 이른 근무 시작 − rules.swap.lockHours(근무표 시간대). 서버는 쓸 때마다 다시 본다 — 내 칸인지,"
                + " 상대가 지금 근무할 멤버이고 모임 멤버인지, 차단 관계가 아닌지(어느 쪽이든, 까닭은 말하지 않는다), 마감 전인지, 근무"
                + " 바꾸기가 켜져 있는지(만들 때), 바꾼 뒤 반드시 지킬 조건을 지키는지(근무표 경계 포함). 반영되면 게시된 근무표의 새"
                + " revision에 바뀐 칸만 얹히고 두 사람 캘린더만 바뀐다(GET /v1/rosters/{id}/published의 assignments[].swappedBy)."
                + " 요청 줄은 요청한 사람·상대·모임장만 본다 — 그 밖은 404 ROSTER_SWAP_NOT_FOUND. 알림은 아직 보내지 않는다(다음 단계).")
public interface RosterSwapApiSpec {

    String STATE_ERRORS = " 409의 details는 [{status}](지금 요청 상태). ROSTER_SWAP_NOT_ALLOWED는 이 사람이 이 단계에서 할 수 없는 일"
            + "(이미 답했거나 닫혔다), ROSTER_SWAP_EXPIRED는 마감이 지나 닫았다, ROSTER_SWAP_STALE은 근무표가 바뀌어 닫았다(닫힘은 남는다).";

    @Operation(
            summary = "근무 바꾸기 후보",
            description =
                    """
                    내 근무(date·shiftId — 게시된 내 칸) 하나를 바꿀 후보. kind=SWAP이면 같은 근무표의 다른 멤버 칸(to)마다, GIVE·OPEN_CALL이면
                    그날 쉬는 멤버마다. 고를 수 있는 것(selectable) 먼저 — 근무 수(load.workDays)가 적은 사람부터 — 그다음 고를 수 없는 것과
                    까닭(reason): POSITION_NOT_ALLOWED(받을 칸의 포지션을 할 수 없다, 맞교환이면 둘 중 하나라도) · UNAVAILABLE(받을 날
                    "안 돼요") · SHIFT_BUSY(상대 근무에 진행 중인 바꾸기) · BREAKS_CONDITIONS(violations — 누가·무엇을·얼마나).
                    load는 바꾼 뒤 상대의 그날 근무(근무 날 수·연속·그 주). 차단 관계인 사람은 아예 없다. 같은 날 같은 근무끼리·이미 받을
                    근무가 있는 칸·마감이 지난 칸은 빠진다. 게시된 근무표의 근무할 멤버(모임장도 근무하면)만.
                    """)
    @ApiResponse(responseCode = "200", description = "후보")
    @ApiResponse(responseCode = "400", description = "ROSTER_SWAP_CELL_NOT_FOUND(내 근무가 아니다) · ROSTER_SWAP_INVALID_KIND")
    @ApiResponse(responseCode = "404", description = "ROSTER_NOT_FOUND · TEAM_NOT_FOUND")
    @ApiResponse(
            responseCode = "409",
            description = "ROSTER_SWAP_DISABLED(근무 바꾸기를 꺼 둔 근무표) · ROSTER_SWAP_EXPIRED(마감이 지났다) ·"
                    + " ROSTER_SWAP_SHIFT_BUSY(이 근무에 진행 중인 바꾸기)")
    SwapCandidatesResponse getSwapCandidates(
            Jwt accessToken, UUID rosterId, LocalDate date, String shiftId, SwapKind kind);

    @Operation(
            summary = "근무 바꾸기 요청",
            description =
                    """
                    {kind: SWAP|GIVE, from: {date, shiftId}, to: {date, shiftId}(SWAP만), targetUserId, message?(200자)}. 칸의 근무와
                    포지션이 함께 옮겨 간다 — 서로 할 수 있으면 포지션이 다른 맞교환도 된다. 넘기기 상대는 그날 쉬어야 한다. 근무표를 잠근 뒤
                    게시본으로 모두 다시 본다. 바꾼 뒤 반드시 지킬 조건을 어기면 409 ROSTER_SWAP_BREAKS_CONDITIONS(details는 어김 목록 —
                    GET /warnings의 violations와 같은 모양). 만들 때의 rules.swap.ownerApproval과 마감이 요청에 적힌다(근무 규칙을 고쳐도
                    열린 요청은 그대로). 상태 PENDING_ACCEPT.
                    """)
    @ApiResponse(responseCode = "201", description = "만든 요청")
    @ApiResponse(
            responseCode = "400",
            description =
                    "ROSTER_SWAP_INVALID_KIND(OPEN_CALL은 다음 단계) · ROSTER_SWAP_CELL_NOT_FOUND · ROSTER_SWAP_INVALID_TARGET(나,"
                            + " 근무할 멤버가 아님, 모임 밖, 차단 관계 — 까닭은 가르지 않는다) · ROSTER_SWAP_SAME_SHIFT ·"
                            + " ROSTER_SWAP_TARGET_WORKS_THAT_DAY(넘기기 상대가 그날 근무) · ROSTER_SWAP_POSITION_NOT_ALLOWED ·"
                            + " ROSTER_SWAP_MEMBER_UNAVAILABLE(받을 날 \"안 돼요\") · ROSTER_SWAP_MESSAGE_TOO_LONG")
    @ApiResponse(responseCode = "404", description = "ROSTER_NOT_FOUND · TEAM_NOT_FOUND")
    @ApiResponse(
            responseCode = "409",
            description = "ROSTER_SWAP_DISABLED · ROSTER_SWAP_EXPIRED · ROSTER_SWAP_SHIFT_BUSY(걸린 근무에 열린 요청) ·"
                    + " ROSTER_SWAP_BREAKS_CONDITIONS")
    ResponseEntity<RosterSwapResponse> requestSwap(Jwt accessToken, UUID rosterId, SwapRequest body);

    @Operation(
            summary = "근무표의 근무 바꾸기(모임장)",
            description = "모임장만. 최근 것부터. status로 거른다(여럿 가능) — 승인 대기 목록은 ?status=PENDING_APPROVAL. 비면 전부(닫힌 것 포함)."
                    + " 열린 요청은 check(지금 게시본으로 다시 센 바꾼 뒤 모양)를 싣는다 — violations가 비면 \"조건 모두 지켜요\".")
    @ApiResponse(responseCode = "200", description = "요청 목록")
    @ApiResponse(responseCode = "403", description = "TEAM_OWNER_ONLY")
    @ApiResponse(responseCode = "404", description = "ROSTER_NOT_FOUND · TEAM_NOT_FOUND")
    List<RosterSwapResponse> listSwaps(Jwt accessToken, UUID rosterId, List<SwapStatus> status);

    @Operation(
            summary = "근무 바꾸기 보기",
            description = "요청한 사람·상대·모임장만. 받는 쪽 시트·승인 시트가 연다. 열린 요청은 check를 싣는다 — 바꾼 뒤 두 사람의 그날 근무(load)와"
                    + " 새로 생기는 어김(있으면 멤버의 수락 버튼을 끈다). draftKept는 모임장에게만.")
    @ApiResponse(responseCode = "200", description = "요청")
    @ApiResponse(responseCode = "404", description = "ROSTER_SWAP_NOT_FOUND · TEAM_NOT_FOUND")
    RosterSwapResponse getSwap(Jwt accessToken, UUID swapId);

    @Operation(
            summary = "근무 바꾸기 수락(상대)",
            description = "상대만, PENDING_ACCEPT에서. 근무표를 잠근 뒤 다시 본다 — 마감이 지났으면 EXPIRED로, 두 사람 중 하나가 근무표에서 빠졌거나"
                    + " 모임을 떠났거나 차단 관계가 됐거나 걸린 칸이 게시본과 다르면 STALE로 닫고 409. 바꾼 뒤 조건을 어기면 409"
                    + " ROSTER_SWAP_BREAKS_CONDITIONS(상태 그대로). 모임장 승인이면 PENDING_APPROVAL, 아니면 바로 반영(APPLIED)."
                    + STATE_ERRORS)
    @ApiResponse(responseCode = "200", description = "수락한 요청")
    @ApiResponse(responseCode = "404", description = "ROSTER_SWAP_NOT_FOUND")
    @ApiResponse(
            responseCode = "409",
            description =
                    "ROSTER_SWAP_NOT_ALLOWED · ROSTER_SWAP_EXPIRED · ROSTER_SWAP_STALE · ROSTER_SWAP_BREAKS_CONDITIONS")
    RosterSwapResponse acceptSwap(Jwt accessToken, UUID swapId);

    @Operation(summary = "근무 바꾸기 거절(상대)", description = "상대만, PENDING_ACCEPT에서 → DECLINED." + STATE_ERRORS)
    @ApiResponse(responseCode = "200", description = "거절한 요청")
    @ApiResponse(responseCode = "404", description = "ROSTER_SWAP_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "ROSTER_SWAP_NOT_ALLOWED")
    RosterSwapResponse declineSwap(Jwt accessToken, UUID swapId);

    @Operation(
            summary = "근무 바꾸기 취소",
            description = "요청한 사람은 승인 전까지(PENDING_ACCEPT·PENDING_APPROVAL), 상대는 수락한 뒤 승인 전까지(PENDING_APPROVAL) →"
                    + " CANCELLED. 수락 전의 상대는 거절한다." + STATE_ERRORS)
    @ApiResponse(responseCode = "200", description = "취소한 요청")
    @ApiResponse(responseCode = "404", description = "ROSTER_SWAP_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "ROSTER_SWAP_NOT_ALLOWED")
    RosterSwapResponse cancelSwap(Jwt accessToken, UUID swapId);

    @Operation(
            summary = "근무 바꾸기 승인(모임장)",
            description = "진행 중인 모임의 모임장만, PENDING_APPROVAL에서. 수락과 같은 다시 보기(EXPIRED·STALE). 바꾼 뒤 조건을 어기면"
                    + " {forced: true}를 함께 보낼 때만 승인된다(\"조건 무시하고 승인\") — 아니면 409 ROSTER_SWAP_BREAKS_CONDITIONS."
                    + " 조건 무시로 들어온 칸은 \"조건 어김\"(forced) 표시가 남는다. 어기지 않으면 forced는 보지 않는다. 승인은 차단과"
                    + " 상관없다. 반영되면 APPLIED — 모임장이 다듬던 초안의 같은 칸을 이미 다르게 고쳤으면 초안은 그대로이고 draftKept가"
                    + " 참이다." + STATE_ERRORS + " 403 TEAM_OWNER_ONLY · 410 TEAM_ENDED는 모임 화면과 같다.")
    @ApiResponse(responseCode = "200", description = "승인한 요청")
    @ApiResponse(responseCode = "404", description = "ROSTER_SWAP_NOT_FOUND")
    @ApiResponse(
            responseCode = "409",
            description =
                    "ROSTER_SWAP_NOT_ALLOWED · ROSTER_SWAP_EXPIRED · ROSTER_SWAP_STALE · ROSTER_SWAP_BREAKS_CONDITIONS")
    RosterSwapResponse approveSwap(Jwt accessToken, UUID swapId, ApproveRequest body);

    @Operation(
            summary = "근무 바꾸기 거절(모임장)",
            description = "진행 중인 모임의 모임장만, PENDING_APPROVAL에서 → REJECTED. 근무는 그대로다." + STATE_ERRORS)
    @ApiResponse(responseCode = "200", description = "거절한 요청")
    @ApiResponse(responseCode = "404", description = "ROSTER_SWAP_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "ROSTER_SWAP_NOT_ALLOWED")
    RosterSwapResponse rejectSwap(Jwt accessToken, UUID swapId);
}
