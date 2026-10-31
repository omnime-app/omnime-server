package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.ScheduleController.OvertimeResponse;
import com.jaeychoi.omnime.app.api.controller.ShiftOvertimeController.OvertimeAnswerRequest;
import com.jaeychoi.omnime.app.api.controller.ShiftOvertimeController.OvertimeRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "ShiftOvertime", description = "근무 연장 — 개인 근무·모임 근무에 연장 남기기, 근무 종료 알림의 답")
public interface ShiftOvertimeApiSpec {

    String WHO = "누가: 개인 근무(응답에 shift가 있는 일정)는 그 일정 주인만, 모임 근무(team.shift가 있는 일정)는 그 근무에 배정된 멤버 본인만."
            + " 모임장·다른 멤버·남의 일정·지운 일정은 404(없는 일정과 같다), 근무가 아닌 일정은 400 NOT_A_SHIFT.";

    @Operation(
            summary = "연장 남기기·고치기",
            description =
                    """
                    근무 일정 하나에 내 연장을 남긴다. 이미 있으면 덮는다(근무 하나 × 사람 하나에 연장 하나). 남긴 사람만 본다 — 일정 응답의
                    shift.overtime(개인 근무)·team.shift.overtime(모임 근무)에 보는 사람 자신의 것만 실린다.
                    언제든 남긴다. 근무가 끝나기 전(지금 < 일정 endAt)에 남긴 것은 "연장 예정"이고 끝난 뒤에는 그냥 "연장"이다 — 따로 칸이
                    없고 앱이 일정 endAt과 지금으로 가른다. 연장 예정(근무 종료 후)이 있으면 근무 종료 알림은 예정이 끝나는 시각에
                    "연장 예정 {길이}대로 근무했나요?"로 간다. 근무가 끝난 뒤에 남기거나 고치면 그 근무에는 근무 종료 알림이 가지 않는다.
                    """
                            + WHO)
    @ApiResponse(responseCode = "200", description = "남긴 연장 {minutes, side, note?}")
    @ApiResponse(
            responseCode = "400",
            description =
                    "SHIFT_OVERTIME_INVALID(minutes 1~720 밖·side 없음·note 200자 초과) · NOT_A_SHIFT · 형식 오류(side가 BEFORE|AFTER 밖)")
    @ApiResponse(responseCode = "404", description = "없거나 지웠거나 내가 남길 수 없는 근무")
    OvertimeResponse put(Jwt accessToken, UUID scheduleId, OvertimeRequest request);

    @Operation(summary = "연장 지우기", description = "내 연장을 지운다. 없었어도 204다. 근무 종료 알림을 받기 전에 지우면 알림은 연장 없는 문구로 간다." + WHO)
    @ApiResponse(responseCode = "204", description = "지웠음(없었어도)")
    @ApiResponse(responseCode = "400", description = "NOT_A_SHIFT")
    @ApiResponse(responseCode = "404", description = "없거나 지웠거나 내가 남길 수 없는 근무")
    ResponseEntity<Void> delete(Jwt accessToken, UUID scheduleId);

    @Operation(
            summary = "근무 종료 알림의 답",
            description =
                    """
                    근무 종료 알림에서 앱을 열지 않고 누르는 두 버튼의 답. 그 뒤로 이 근무에는 다시 묻지 않는다. 같은 답을 다시 보내도 204다.
                    NONE([안 했어요]) — 연장을 건드리지 않는다(그사이 남긴 연장이 있으면 그대로).
                    AS_PLANNED([예정대로 기록]) — plannedMinutes(알림 data의 plannedMinutes)를 지금 예정과 맞춰 본다. 같으면 예정이
                    그대로 기록이다(연장 값은 바뀌지 않는다). 그사이 예정을 고쳤거나 지웠으면 409 SHIFT_OVERTIME_PLAN_CHANGED.
                    [했어요]·[시간 변경]은 이 끝점이 아니라 앱을 열어 연장 입력 창 → PUT /v1/schedules/{scheduleId}/overtime이다.
                    """
                            + WHO)
    @ApiResponse(responseCode = "204", description = "답을 남겼음")
    @ApiResponse(
            responseCode = "400",
            description = "SHIFT_OVERTIME_INVALID(answer 없음·AS_PLANNED인데 plannedMinutes 없음) · NOT_A_SHIFT · 형식 오류")
    @ApiResponse(responseCode = "404", description = "없거나 지웠거나 내가 남길 수 없는 근무")
    @ApiResponse(responseCode = "409", description = "SHIFT_OVERTIME_PLAN_CHANGED — 알림 뒤에 연장 예정이 바뀌었거나 지워졌음")
    ResponseEntity<Void> answer(Jwt accessToken, UUID scheduleId, OvertimeAnswerRequest request);
}
