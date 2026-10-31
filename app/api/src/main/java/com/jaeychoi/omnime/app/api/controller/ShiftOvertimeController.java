package com.jaeychoi.omnime.app.api.controller;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.ScheduleController.OvertimeResponse;
import com.jaeychoi.omnime.app.api.controller.spec.ShiftOvertimeApiSpec;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.RecordShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimeAnswer;

import lombok.RequiredArgsConstructor;

/**
 * 근무의 연장 남기기·고치기·지우기와 근무 종료 알림의 답(연장 기획 2026-10-31 3·4-1·4-2절). 개인 근무와 모임 근무가 같은 끝점이다 — 누가
 * 남길 수 있나(개인 근무는 주인, 모임 근무는 배정된 멤버)는 {@link RecordShiftOvertime}이 막는다.
 */
@RequiredArgsConstructor
@RestController
public class ShiftOvertimeController implements ShiftOvertimeApiSpec {

    private final RecordShiftOvertime recordShiftOvertime;

    /** 값 검사(1~720분·쪽·메모 200자)는 도메인 모델 하나가 한다 — 어긋나면 400 {@code SHIFT_OVERTIME_INVALID}. */
    @Override
    @PutMapping("/v1/schedules/{scheduleId}/overtime")
    public OvertimeResponse put(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID scheduleId,
            @RequestBody OvertimeRequest request) {
        ShiftOvertime recorded = recordShiftOvertime.record(
                AuthenticatedUserId.of(accessToken),
                scheduleId,
                new ShiftOvertime(request.minutes() == null ? 0 : request.minutes(), request.side(), request.note()));
        return OvertimeResponse.of(recorded);
    }

    @Override
    @DeleteMapping("/v1/schedules/{scheduleId}/overtime")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID scheduleId) {
        recordShiftOvertime.clear(AuthenticatedUserId.of(accessToken), scheduleId);
        return ResponseEntity.noContent().build();
    }

    @Override
    @PostMapping("/v1/schedules/{scheduleId}/overtime/answer")
    public ResponseEntity<Void> answer(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID scheduleId,
            @RequestBody OvertimeAnswerRequest request) {
        recordShiftOvertime.answer(
                AuthenticatedUserId.of(accessToken), scheduleId, request.answer(), request.plannedMinutes());
        return ResponseEntity.noContent().build();
    }

    /**
     * @param minutes 연장 길이(분, 1~720)
     * @param side {@code AFTER}(근무 종료 후) · {@code BEFORE}(근무 시작 전, 조기 출근)
     * @param note 한 줄 메모(선택, 최대 200자). 비우면 메모 없음
     */
    public record OvertimeRequest(Integer minutes, ShiftOvertime.Side side, String note) {}

    /**
     * @param answer {@code NONE}([안 했어요]) · {@code AS_PLANNED}([예정대로 기록])
     * @param plannedMinutes {@code AS_PLANNED}일 때 알림이 보여 준 예정 길이(알림 data의 plannedMinutes). 지금 예정과 다르면 409
     */
    public record OvertimeAnswerRequest(ShiftOvertimeAnswer answer, Integer plannedMinutes) {}
}
