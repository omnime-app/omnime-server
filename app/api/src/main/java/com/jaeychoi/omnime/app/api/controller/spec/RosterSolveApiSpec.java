package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.RosterController.RosterResponse;
import com.jaeychoi.omnime.app.api.controller.RosterSolveController.CandidateResponse;
import com.jaeychoi.omnime.app.api.controller.RosterSolveController.ChooseRequest;
import com.jaeychoi.omnime.app.api.controller.RosterSolveController.SolveRunCreated;
import com.jaeychoi.omnime.app.api.controller.RosterSolveController.SolveRunRequest;
import com.jaeychoi.omnime.app.api.controller.RosterSolveController.SolveRunResponse;
import com.jaeychoi.omnime.domain.roster.solve.SolveKind;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(
        name = "Roster solve",
        description = "근무표 계산(풀이기) — 대안 다섯(FULL)·빈 칸만 채우기(FILL)·하나를 풀면 되는지(WHAT_IF), 계산 상태, 대안 미리 보기,"
                + " 고르기, 빈 칸만 채우기의 적용·되돌리기. 모두 모임장만. 계산은 요청 안에서 돌지 않는다 — 202로 runId를 주고 워커가 푼다."
                + " 끝나면(FULL만) 모임장에게 알림(data.type roster_run, 열쇠 team:roster:{id}:run:{runId}). 계산 중(SOLVING)은 근무표"
                + " 상태가 아니라 계산의 QUEUED·RUNNING이다. \"만들 수 없어요\"는 PROVEN_IMPOSSIBLE일 때만 — 나머지는 \"찾지 못했어요\".")
public interface RosterSolveApiSpec {

    String OWNER_ERRORS = " 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 404 ROSTER_NOT_FOUND는 근무표 화면과 같다.";

    @Operation(
            summary = "계산 시작",
            description =
                    """
                    kind FULL — 성격 다섯(BALANCED·MOST_REQUESTS·EVEN_COUNTS·EVEN_WEEKENDS·SHORT_RUNS)으로 다섯 번 푼다. 두 성격이 같은 답이면
                    다음 seed로 다르게 다시. 찾으면 근무표가 CHOOSING으로 간다(게시된 근무표는 PUBLISHED 그대로). keepManual(기본 참)은
                    다듬기의 직접 고친 칸(MANUAL)을 고정한다. "다른 대안 5개 더 보기"는 seedOffset + 1, "더 오래 찾아보기"는
                    timeLimitSeconds(대안 하나당, 1~60, 기본 10). allowShortCells는 신청 때문에 부족한 칸의 필요 인원을 이번 계산에서만 할 수
                    있는 사람 수로 낮춘다. kind FILL — 다듬기의 칸을 고정하고(허용되지 않은 어김이 든 칸은 빼고) 빈 칸만 채운 대안 하나.
                    다듬기·게시 뒤 편집에서만. kind WHAT_IF — relax {conditionType, value}(value가 비면 그 조건을 끈다; 반드시 지킬 조건만)로
                    되는지만 짧게 본다(feasible). 다른 계산을 덮지 않고, 한 근무표에 동시에 5개까지. "만들 수 있어요"를 보면 같은 relax로 FULL을
                    보낸다 — 그 계산에만 쓰고 근무표 규칙은 바꾸지 않는다(대안에 relaxed로 보인다). FILL은 relax를 받지 않는다.
                    서버가 다시 본다: 모임장 · 상태(만드는 중·신청 받는 중 → 409 ROSTER_NOT_SOLVABLE, CHOOSING의 FILL → ROSTER_NOT_SOLVABLE) ·
                    사전 점검(409 ROSTER_PRECHECK_FAILED + details, relax가 있으면 푼 규칙으로) · 계산 하나만 — FULL·FILL은 대기·실행 중인 계산을 CANCELLED로 덮는다. 같은 입력·같은 seed로 끝난 계산이 있으면
                    다시 풀지 않고 결과를 옮긴다. 게시된 적이 있는 근무표는 지난날(근무표 시간대의 오늘보다 앞선 날)을 풀지 않는다 — 다듬기의
                    그날 칸을 고정된 과거로 두고(연속·휴식·한 주 조건만 이어 센다, 그날의 부족·어김은 고치려 들지 않는다) 대안에 그대로
                    싣는다. 기간이 다 지난 게시된 근무표는 409 ROSTER_DAY_PASSED.
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "202", description = "실렸다 — {runId, status: QUEUED}")
    @ApiResponse(
            responseCode = "400",
            description = "ROSTER_INVALID_SOLVE_REQUEST(kind 없음 · 시간 상한 범위 밖 · WHAT_IF에 relax가 없다 · FILL에 relax가 있다) ·"
                    + " ROSTER_INVALID_RELAX(반드시 지킬 조건으로 켜져 있지 않다) · ROSTER_RULES_CONDITION_VALUE_OUT_OF_RANGE")
    @ApiResponse(
            responseCode = "409",
            description = "ROSTER_NOT_SOLVABLE · ROSTER_PRECHECK_FAILED · ROSTER_TOO_MANY_RUNS(WHAT_IF 5개가 이미 돈다) ·"
                    + " ROSTER_DAY_PASSED(게시된 근무표의 기간이 다 지났다)")
    ResponseEntity<SolveRunCreated> startSolveRun(Jwt accessToken, UUID rosterId, SolveRunRequest request);

    @Operation(
            summary = "가장 최근 계산",
            description = "kind(기본 FULL, FILL도 된다)의 가장 최근 계산 — 카드와 대안 고르기가 읽는다(카드는 FULL만 본다). WHAT_IF는 묻지"
                    + " 않는다. 모양은 계산 하나와 같다." + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "계산이 없다 (ROSTER_RUN_NOT_FOUND)")
    SolveRunResponse latestSolveRun(Jwt accessToken, UUID rosterId, SolveKind kind);

    @Operation(
            summary = "계산 하나",
            description =
                    """
                    status QUEUED·RUNNING이면 "근무표를 만들고 있어요…". DONE이면 outcome — FOUND(candidates), PROVEN_IMPOSSIBLE(conflict
                    {conditions [{type, value, label, relaxable, suggestedValue}], summary}; relaxable이면 relax {conditionType: type,
                    value: suggestedValue}로 WHAT_IF를 보낸다 — 풀어 볼 값은 서버가 고른다; 부딪힌 조건을 증명했을 때만이라 conditions는 비지
                    않는다), TIMED_OUT(시간 안에 못 찾았거나 답 없음을 시간 안에 설명하지 못했다 — 조건에 가장 부합한 근무표 하나,
                    violations > 0 — 고르면 어긴 칸이 다듬기 경고로 남는다), SHORTAGE(shortages, 풀이기를 돌리지
                    않았다). WHAT_IF는 feasible만. FAILED면 failure("지금은 근무표를 만들지 못했어요. 잠시 후 다시 계산해 주세요.").
                    CANCELLED는 새 계산이 덮었다. seedOffset·timeLimitSeconds·relaxed는 요청한 값이다.
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "그 근무표의 계산이 아니다 (ROSTER_RUN_NOT_FOUND)")
    SolveRunResponse getSolveRun(Jwt accessToken, UUID rosterId, UUID runId);

    @Operation(
            summary = "대안 미리 보기",
            description =
                    "칸 전부, 사람마다 근무 일수·신청 반영·못 들어준 수(offWishMissed·shiftWishMissed)·미신청, 다른 칸(differsFrom — 대안 다섯이면 같은 계산의 1번과,"
                            + " 빈 칸만 채우기면 지금 다듬기와), 빈 칸만 채우기는 사람마다 바뀌는 칸 수(changes [{userId, changedCells}]). summary.relaxed는 그 계산이 푼 조건. 게시하면 고르지 않은 대안은 지워진다."
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "그 근무표의 대안이 아니거나 지웠다 (ROSTER_CANDIDATE_NOT_FOUND)")
    CandidateResponse getCandidate(Jwt accessToken, UUID rosterId, UUID candidateId);

    @Operation(
            summary = "대안 고르기",
            description =
                    """
                    대안 다섯(FULL)의 대안으로 다듬기를 통째로 바꾼다(출처 SOLVER) — 근무표는 EDITING(게시된 근무표는 PUBLISHED 그대로).
                    CHOOSING·EDITING·PUBLISHED에서. 다듬기에서 직접 고친 칸(MANUAL)이 사라지게 되면 discardEdits: true가
                    있어야 한다(409 ROSTER_DRAFT_HAS_EDITS, details [{manualCells}]) — 대안이 그 칸을 그대로 담고 있으면(직접 고친 칸 남기기)
                    묻지 않고 그 칸은 MANUAL로 남는다. 그사이 빠진 멤버·할 수 없게 된 포지션·"안 돼요"가 된 날의 칸은 넣지 않는다.
                    게시된 적이 있는 근무표는 오늘(근무표 시간대)부터만 바꾼다 — 지난날의 칸은 다듬기 그대로다(빈 칸만 채우기 적용·되돌리기도).
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "근무표 전체")
    @ApiResponse(responseCode = "404", description = "ROSTER_CANDIDATE_NOT_FOUND")
    @ApiResponse(
            responseCode = "409",
            description = "ROSTER_CANDIDATE_NOT_CHOOSABLE(대안 다섯의 대안이 아니거나 고를 수 없는 상태) · ROSTER_DRAFT_HAS_EDITS")
    RosterResponse chooseCandidate(Jwt accessToken, UUID rosterId, UUID candidateId, ChooseRequest request);

    @Operation(
            summary = "빈 칸만 채우기 적용",
            description = "빈 칸만 채우기(FILL)의 대안을 다듬기에 적용한다 — 정한 칸은 표시(출처·이번만 허용·조건 무시)를 그대로 두고 새 칸은"
                    + " SOLVER. 계산한 뒤 다듬기가 바뀌었으면 409 ROSTER_DRAFT_CHANGED(다시 계산). 한 번만. 응답은 근무표 전체(GET /v1/rosters/{id}와 같다)."
                    + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "적용한 뒤의 근무표 전체")
    @ApiResponse(responseCode = "404", description = "ROSTER_CANDIDATE_NOT_FOUND")
    @ApiResponse(
            responseCode = "409",
            description =
                    "ROSTER_NOT_EDITING · ROSTER_CANDIDATE_NOT_CHOOSABLE(빈 칸만 채우기가 아니거나 이미 적용) · ROSTER_DRAFT_CHANGED")
    RosterResponse applyFill(Jwt accessToken, UUID rosterId, UUID candidateId);

    @Operation(
            summary = "빈 칸만 채우기 되돌리기",
            description =
                    "적용하기 전의 다듬기로 되돌린다 — 한 번, 적용한 직후의 다듬기 그대로일 때만(아니면 409 ROSTER_FILL_NOT_UNDOABLE)." + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "되돌린 뒤의 근무표 전체")
    @ApiResponse(responseCode = "409", description = "ROSTER_NOT_EDITING · ROSTER_FILL_NOT_UNDOABLE")
    RosterResponse undoFill(Jwt accessToken, UUID rosterId, UUID candidateId);
}
