package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.RosterTemplateController.RosterTemplateRequest;
import com.jaeychoi.omnime.app.api.controller.RosterTemplateController.RosterTemplateResponse;
import com.jaeychoi.omnime.app.api.controller.RosterTemplateController.RosterTemplateSummaryResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Roster templates", description = "모임 근무 규칙(틀) — 포지션·근무 시간대·필요 인원·근무 조건·짝. 모임장만")
public interface RosterTemplateApiSpec {

    String RULES =
            """
            규칙 덩어리(rules) — 포지션(id·name·shortName, 10개까지, 비우면 포지션 없이 근무만 나눈다), 근무 시간대(id·name·code·start·end·
            breakMinutes·night·color, 1~6개. end가 start보다 이르면 다음 날 끝난다. night를 비우면 22~06시와 3시간 이상 겹칠 때 야간),
            필요 인원(shiftId × positionId마다 weekday·weekend 0~9, 없는 칸은 0명), 공휴일 인원(holidayMode WEEKEND 기본·WEEKDAY·NONE),
            근무 조건(conditions {type, value, hard}. 비우면(null) 기본 조건을 모두 켠 채 시작하고 빈 목록이면 모두 끈다. 종류:
            WEEKLY_MAX_DAYS 5 · WEEKLY_MIN_DAYS 2 · MAX_CONSECUTIVE_DAYS 5 · MIN_REST_HOURS 11 · WEEKLY_MAX_HOURS 52 ·
            MAX_CONSECUTIVE_NIGHTS 3 · REST_AFTER_NIGHTS 48 · MONTHLY_MAX_NIGHTS 14 · NO_NIGHT_OFF_DAY · ONE_SHIFT_PER_DAY(반드시만) ·
            NO_CLOSE_THEN_OPEN(반드시만) · EVEN_WEEKENDS · EVEN_COUNTS · CARRY_OVER_COUNTS(셋은 되도록만) · MAX_OFF_WISHES 4 ·
            MAX_UNAVAILABLE(비우면 기간의 절반, 둘은 반드시만). 모르는 종류는 400), 짝(pairs {kind TOGETHER|APART, first, second,
            from, to, hard}, 20개까지, 두 사람은 모임 멤버. TOGETHER는 first가 근무하는 날 second도 같은 근무에).
            포지션·근무 시간대의 id는 앱이 정하는 열쇠다(영문·숫자·-·_ 1~40자, 겹치지 않음). 필요 인원·근무할 멤버·배정이 이 id로 가리킨다.
            """;

    @Operation(summary = "근무 규칙 목록", description = "만든 차례. 지운 것은 빠진다. 한 줄에 요약 숫자(포지션·근무 시간대·하루 평일·주말 인원·조건 수).")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "모임장이 아님 (code TEAM_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "멤버가 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    List<RosterTemplateSummaryResponse> listRosterTemplates(Jwt accessToken, UUID teamId);

    @Operation(summary = "근무 규칙 하나")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "모임장이 아님 (code TEAM_OWNER_ONLY)")
    @ApiResponse(
            responseCode = "404",
            description = "없거나 지운 근무 규칙 (code ROSTER_TEMPLATE_NOT_FOUND) · 없는 모임 (TEAM_NOT_FOUND)")
    RosterTemplateResponse getRosterTemplate(Jwt accessToken, UUID teamId, UUID templateId);

    @Operation(summary = "근무 규칙 만들기", description = "이름 1~30자. " + RULES)
    @ApiResponse(responseCode = "201", description = "만들었다")
    @ApiResponse(
            responseCode = "400",
            description = "이름이 비었거나 김 (ROSTER_NAME_BLANK · ROSTER_NAME_TOO_LONG) · 규칙 덩어리가 틀림"
                    + " (ROSTER_RULES_<까닭>, 예: ROSTER_RULES_UNKNOWN_CONDITION · ROSTER_RULES_NO_SHIFTS) · 짝에 모임 밖 사람"
                    + " (ROSTER_NOT_TEAM_MEMBER)")
    @ApiResponse(responseCode = "403", description = "모임장이 아님 (code TEAM_OWNER_ONLY)")
    @ApiResponse(responseCode = "410", description = "끝났거나 삭제 대기인 모임 (code TEAM_ENDED)")
    ResponseEntity<RosterTemplateResponse> createRosterTemplate(
            Jwt accessToken, UUID teamId, RosterTemplateRequest request);

    @Operation(summary = "근무 규칙 고치기", description = "이름과 규칙 덩어리를 통째로 바꾼다. 이미 만든 근무표는 그대로다(만들 때 복사해 들었다). " + RULES)
    @ApiResponse(responseCode = "200", description = "고친 근무 규칙")
    @ApiResponse(responseCode = "400", description = "만들기와 같다")
    @ApiResponse(responseCode = "404", description = "없거나 지운 근무 규칙 (code ROSTER_TEMPLATE_NOT_FOUND)")
    RosterTemplateResponse editRosterTemplate(
            Jwt accessToken, UUID teamId, UUID templateId, RosterTemplateRequest request);

    @Operation(summary = "근무 규칙 지우기", description = "지움 표시만 한다. 이 규칙으로 만든 근무표는 그대로다.")
    @ApiResponse(responseCode = "204", description = "지웠다")
    @ApiResponse(responseCode = "404", description = "없거나 이미 지운 근무 규칙 (code ROSTER_TEMPLATE_NOT_FOUND)")
    ResponseEntity<Void> deleteRosterTemplate(Jwt accessToken, UUID teamId, UUID templateId);
}
