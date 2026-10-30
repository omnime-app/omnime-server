package com.jaeychoi.omnime.app.api.controller.spec;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.RosterSwapController.ApproveRequest;
import com.jaeychoi.omnime.app.api.controller.RosterSwapController.CellRef;
import com.jaeychoi.omnime.app.api.controller.RosterSwapController.MySwapsResponse;
import com.jaeychoi.omnime.app.api.controller.RosterSwapController.RosterSwapResponse;
import com.jaeychoi.omnime.app.api.controller.RosterSwapController.SwapCandidatesResponse;
import com.jaeychoi.omnime.app.api.controller.RosterSwapController.SwapOwnerAlertResponse;
import com.jaeychoi.omnime.app.api.controller.RosterSwapController.SwapRequest;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(
        name = "Roster swaps",
        description = "근무 바꾸기 — 게시된 근무표에서 멤버가 자기 근무를 맞교환(SWAP)하거나 그날 쉬는 동료에게 넘기거나(GIVE),"
                + " 맡을 수 있는 사람 모두에게 묻고 먼저 맡은 한 사람에게 넘긴다(OPEN_CALL, 대신할 사람 찾기)."
                + " 상태: PENDING_ACCEPT --accept--> PENDING_APPROVAL --approve--> APPLIED. 모임장 승인을 끈 근무표(요청을 만들 때의"
                + " rules.swap.ownerApproval)이거나 모임장이 두 사람 중 하나면 accept가 바로 APPLIED다. 닫힘: DECLINED(상대 거절) ·"
                + " REJECTED(모임장 거절) · CANCELLED · EXPIRED(마감) · STALE(근무표가 바뀌었거나 사람이 떠남 — \"근무표가 바뀌어 근무"
                + " 바꾸기가 닫혔어요.\"). 닫힌 요청도 남는다. 한 근무에 열린 요청 하나."
                + " 마감 = 걸린 칸 중 가장 이른 근무 시작 − rules.swap.lockHours(근무표 시간대). 서버는 쓸 때마다 다시 본다 — 내 칸인지,"
                + " 상대가 지금 근무할 멤버이고 모임 멤버인지, 차단 관계가 아닌지(어느 쪽이든, 까닭은 말하지 않는다), 마감 전인지, 근무"
                + " 바꾸기가 켜져 있는지(만들 때), 바꾼 뒤 반드시 지킬 조건을 지키는지(근무표 경계 포함). 반영되면 게시된 근무표의 새"
                + " revision에 바뀐 칸만 얹히고 두 사람 캘린더만 바뀐다(GET /v1/rosters/{id}/published의 assignments[].swappedBy)."
                + " 요청 줄은 요청한 사람·상대·모임장만 본다 — 그 밖은 404 ROSTER_SWAP_NOT_FOUND. 대신할 사람 찾기는 맡은 사람이 생기기"
                + " 전까지 물은 사람도 자기 초대만 보고, 맡은 뒤의 다른 물은 사람은 409 ROSTER_SWAP_TAKEN(\"다른 멤버가 맡았어요.\")."
                + " 알림(푸시 data.type roster_swap — swapId·rosterId·teamId·event)은 커밋 뒤에 요청·소식·받는 사람마다 한 번 간다."
                + " event: request · invite · accepted · taken · approval · applied · draft-kept · declined · rejected · cancelled"
                + " · expired · stale · owner-alert. 물을 사람이 없어 요청 없이 모임장에게 알린 것만 data.type"
                + " roster_swap_no_candidates(rosterId·teamId·userId·date·shiftId). 마감이 지난 열린 요청은 정기 작업이 EXPIRED로"
                + " 닫는다.")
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
                    근무가 있는 칸·마감이 지난 칸은 빠진다. 게시된 근무표의 근무할 멤버(모임장도 근무하면)만. kind=OPEN_CALL이고 물을
                    사람이 없어 이 근무로 모임장에게 알렸으면 ownerAlertedAt("알렸어요")을 싣는다.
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
            summary = "모임장에게 알리기(물을 사람이 없을 때)",
            description =
                    """
                    {date, shiftId} — 게시된 내 근무 하나. 대신할 사람 찾기에 물을 사람이 0명이라 요청을 만들 수 없을 때(GET swap-candidates?kind=
                    OPEN_CALL에 selectable이 없음) 모임장에게 한 번 알린다 — "민지님이 12월 12일(토) 오픈을 대신할 사람을 찾고 있어요."(푸시
                    data.type roster_swap_no_candidates). 근무표를 잠근 뒤 서버가 다시 본다: 내 칸인지, 근무 바꾸기가 켜져 있는지, 마감
                    전인지, 이 근무에 열린 요청이 없는지, 지금도 맡을 수 있는 사람이 0명인지, 내가 모임장이 아닌지. 한 사람의 한 근무에 한
                    번이다 — 이미 알렸으면 200으로 처음 알린 때와 alreadyAlerted: true를 돌려주고 다시 보내지 않는다. 앱은 둘 다 "알렸어요"를
                    그린다. 알렸는지는 GET swap-candidates?kind=OPEN_CALL의 ownerAlertedAt으로도 본다. 게시된 근무표의 근무할 멤버만.
                    """)
    @ApiResponse(responseCode = "200", description = "{alertedAt, alreadyAlerted}")
    @ApiResponse(responseCode = "400", description = "ROSTER_SWAP_CELL_NOT_FOUND(내 근무가 아니다)")
    @ApiResponse(responseCode = "404", description = "ROSTER_NOT_FOUND · TEAM_NOT_FOUND")
    @ApiResponse(
            responseCode = "409",
            description = "ROSTER_SWAP_DISABLED · ROSTER_SWAP_EXPIRED · ROSTER_SWAP_SHIFT_BUSY(이 근무에 진행 중인 바꾸기) ·"
                    + " ROSTER_SWAP_HAS_CANDIDATES(맡을 수 있는 사람이 있다 — 대신할 사람 찾기로) · ROSTER_SWAP_OWNER_EDITS(모임장 자신의"
                    + " 근무 — 근무표 편집으로)")
    SwapOwnerAlertResponse alertOwnerOfShift(Jwt accessToken, UUID rosterId, CellRef body);

    @Operation(
            summary = "근무 바꾸기 요청",
            description =
                    """
                    {kind: SWAP|GIVE|OPEN_CALL, from: {date, shiftId}, to: {date, shiftId}(SWAP만), targetUserId(SWAP·GIVE),
                    message?(200자)}. 칸의 근무와 포지션이 함께 옮겨 간다 — 서로 할 수 있으면 포지션이 다른 맞교환도 된다. 넘기기 상대는 그날
                    쉬어야 한다. 근무표를 잠근 뒤 게시본으로 모두 다시 본다. 바꾼 뒤 반드시 지킬 조건을 어기면 409
                    ROSTER_SWAP_BREAKS_CONDITIONS(details는 어김 목록 — GET /warnings의 violations와 같은 모양). 만들 때의
                    rules.swap.ownerApproval과 마감이 요청에 적힌다(근무 규칙을 고쳐도 열린 요청은 그대로). 상태 PENDING_ACCEPT.
                    OPEN_CALL(대신할 사람 찾기)은 targetUserId를 비운다 — 서버가 그 순간 고를 수 있는 넘기기 후보(GET swap-candidates?kind=
                    OPEN_CALL의 selectable) 모두를 물은 사람(invitees)으로 적는다. 빼거나 고를 수 없다(고르려면 GIVE). 물을 사람이 없으면
                    요청을 만들지 않고 409 ROSTER_SWAP_NO_CANDIDATES("맡을 수 있는 사람이 없어요.").
                    """)
    @ApiResponse(responseCode = "201", description = "만든 요청")
    @ApiResponse(
            responseCode = "400",
            description =
                    "ROSTER_SWAP_INVALID_KIND(kind 없음) · ROSTER_SWAP_CELL_NOT_FOUND · ROSTER_SWAP_INVALID_TARGET(나,"
                            + " 근무할 멤버가 아님, 모임 밖, 차단 관계 — 까닭은 가르지 않는다. OPEN_CALL에 상대를 적었다) ·"
                            + " ROSTER_SWAP_SAME_SHIFT ·"
                            + " ROSTER_SWAP_TARGET_WORKS_THAT_DAY(넘기기 상대가 그날 근무) · ROSTER_SWAP_POSITION_NOT_ALLOWED ·"
                            + " ROSTER_SWAP_MEMBER_UNAVAILABLE(받을 날 \"안 돼요\") · ROSTER_SWAP_MESSAGE_TOO_LONG")
    @ApiResponse(responseCode = "404", description = "ROSTER_NOT_FOUND · TEAM_NOT_FOUND")
    @ApiResponse(
            responseCode = "409",
            description = "ROSTER_SWAP_DISABLED · ROSTER_SWAP_EXPIRED · ROSTER_SWAP_SHIFT_BUSY(걸린 근무에 열린 요청) ·"
                    + " ROSTER_SWAP_BREAKS_CONDITIONS · ROSTER_SWAP_NO_CANDIDATES(OPEN_CALL에 물을 사람이 없다)")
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
                    + " 새로 생기는 어김(있으면 멤버의 수락 버튼을 끈다). draftKept는 모임장에게만. OPEN_CALL은 invitees(물은 사람과"
                    + " answer NONE|DECLINED)를 싣는다 — 요청한 사람·모임장에게는 모두, 물은 사람에게는 자기 한 줄. 아직 아무도 맡지 않았으면"
                    + " 물은 사람의 check는 그 사람이 맡는다고 센 것이고 요청한 사람·모임장에게는 check가 없다. 맡은 사람이 생긴 뒤 다른 물은"
                    + " 사람이 열면 409 ROSTER_SWAP_TAKEN(details 없음). ownerAlertedAt은 요청한 사람·모임장에게만.")
    @ApiResponse(responseCode = "200", description = "요청")
    @ApiResponse(responseCode = "404", description = "ROSTER_SWAP_NOT_FOUND · TEAM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "ROSTER_SWAP_TAKEN(대신할 사람 찾기를 다른 멤버가 맡았다)")
    RosterSwapResponse getSwap(Jwt accessToken, UUID swapId);

    @Operation(
            summary = "나에게 온 근무 바꾸기",
            description = "이 모임에서 내가 근무할 멤버인 게시된 근무표의 열린 요청 둘 — toAnswer(내가 답할 것: 수락을 기다리는 요청의 상대,"
                    + " 또는 아직 아무도 맡지 않은 대신할 사람 찾기에서 물은 사람인데 답하지 않았다. 요청한 사람과 차단 관계가 된 물은 사람은"
                    + " 빠진다)와 sent(내가 보낸 열린 요청). 둘 다 마감이 이른 것부터. 줄은 GET /v1/roster-swaps/{swapId}와 같은 본문이고 같은"
                    + " 보는 범위다 — 물은 사람에게는 자기 초대 한 줄과 자기가 맡는다고 센 check, 이름은 차단 관계면 빠진다(모임장은 늘 본다)."
                    + " 닫힌 요청은 싣지 않는다. 근무표 카드(GET /v1/teams/{teamId}/roster-cards)의 swapsToAnswer가 toAnswer의 근무표별 수다."
                    + " Omni의 \"나한테 온 거 있어?\"도 같은 자료로 답한다.")
    @ApiResponse(responseCode = "200", description = "{toAnswer, sent}")
    @ApiResponse(responseCode = "404", description = "TEAM_NOT_FOUND")
    MySwapsResponse listMySwaps(Jwt accessToken, UUID teamId);

    @Operation(
            summary = "근무 바꾸기 수락(상대) · 맡을게요(물은 사람)",
            description = "상대만, PENDING_ACCEPT에서. 근무표를 잠근 뒤 다시 본다 — 마감이 지났으면 EXPIRED로, 두 사람 중 하나가 근무표에서 빠졌거나"
                    + " 모임을 떠났거나 차단 관계가 됐거나 걸린 칸이 게시본과 다르면 STALE로 닫고 409. 바꾼 뒤 조건을 어기면 409"
                    + " ROSTER_SWAP_BREAKS_CONDITIONS(상태 그대로). 모임장 승인이면 PENDING_APPROVAL, 아니면 바로 반영(APPLIED)."
                    + " OPEN_CALL은 물은 사람의 \"맡을게요\" — 아직 PENDING_ACCEPT이고 맡은 사람이 없을 때만 그 사람이 target이 된다(동시에"
                    + " 눌러도 한 사람만, 늦은 사람은 409 ROSTER_SWAP_TAKEN). 맡을 때 그 사람으로 다시 센다 — 그날 근무가 생겼거나 그"
                    + " 포지션을 할 수 없게 됐거나 그날 \"안 돼요\"면 409 ROSTER_SWAP_CANNOT_TAKE, 조건을 어기면 409"
                    + " ROSTER_SWAP_BREAKS_CONDITIONS — 둘 다 요청은 열린 채다. 이미 \"어려워요\"라고 했으면 NOT_ALLOWED. 맡으면 넘기기를"
                    + " 수락한 것과 같다(모임장이 두 사람 중 하나면 바로 반영)."
                    + STATE_ERRORS)
    @ApiResponse(responseCode = "200", description = "수락한 요청")
    @ApiResponse(responseCode = "404", description = "ROSTER_SWAP_NOT_FOUND")
    @ApiResponse(
            responseCode = "409",
            description =
                    "ROSTER_SWAP_NOT_ALLOWED · ROSTER_SWAP_EXPIRED · ROSTER_SWAP_STALE · ROSTER_SWAP_BREAKS_CONDITIONS ·"
                            + " ROSTER_SWAP_TAKEN · ROSTER_SWAP_CANNOT_TAKE")
    RosterSwapResponse acceptSwap(Jwt accessToken, UUID swapId);

    @Operation(
            summary = "근무 바꾸기 거절(상대) · 어려워요(물은 사람)",
            description = "상대만, PENDING_ACCEPT에서 → DECLINED. OPEN_CALL은 물은 사람의 \"어려워요\" — 맡은 사람이 없는 PENDING_ACCEPT에서"
                    + " 한 번(두 번째는 NOT_ALLOWED). 상태는 그대로이고 invitees의 answer가 DECLINED가 된다. 지금도 맡을 수 있는 물은"
                    + " 사람(근무표에 있고 모임 멤버이며 요청한 사람과 차단 관계가 아닌)이 모두 어렵다고 하면 → DECLINED(\"대신할 사람을"
                    + " 찾지 못했어요.\"). 다른 사람이 맡은 뒤면 409 ROSTER_SWAP_TAKEN." + STATE_ERRORS)
    @ApiResponse(responseCode = "200", description = "거절한 요청")
    @ApiResponse(responseCode = "404", description = "ROSTER_SWAP_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "ROSTER_SWAP_NOT_ALLOWED · ROSTER_SWAP_TAKEN")
    RosterSwapResponse declineSwap(Jwt accessToken, UUID swapId);

    @Operation(
            summary = "근무 바꾸기 취소",
            description = "요청한 사람은 승인 전까지(PENDING_ACCEPT·PENDING_APPROVAL), 상대는 수락한 뒤 승인 전까지(PENDING_APPROVAL) →"
                    + " CANCELLED. 수락 전의 상대는 거절한다. OPEN_CALL을 맡기 전에 취소하면 초대도 함께 닫힌다(물은 사람은 닫힌"
                    + " 요청을 보고 답할 수 없다). 물은 사람은 취소하지 않는다(어려워요)." + STATE_ERRORS)
    @ApiResponse(responseCode = "200", description = "취소한 요청")
    @ApiResponse(responseCode = "404", description = "ROSTER_SWAP_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "ROSTER_SWAP_NOT_ALLOWED")
    RosterSwapResponse cancelSwap(Jwt accessToken, UUID swapId);

    @Operation(
            summary = "모임장에게 알리기(대신할 사람 찾기)",
            description = "요청한 사람만. 아무도 맡지 않고 닫힌 OPEN_CALL(모두 어려워요 DECLINED · 마감 EXPIRED)에서 한 번 — 모임장에게"
                    + " \"민지님이 12월 12일(토) 오픈을 대신할 사람을 찾지 못했어요.\"(event owner-alert). 응답의 ownerAlertedAt이"
                    + " 채워진다. 그 밖의 상태·종류·두 번째·요청한 사람이 모임장이면 409 ROSTER_SWAP_NOT_ALLOWED." + STATE_ERRORS)
    @ApiResponse(responseCode = "200", description = "알린 요청")
    @ApiResponse(responseCode = "404", description = "ROSTER_SWAP_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "ROSTER_SWAP_NOT_ALLOWED")
    RosterSwapResponse alertOwner(Jwt accessToken, UUID swapId);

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
