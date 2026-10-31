package com.jaeychoi.omnime.app.api.controller;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.PersonalShiftResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleResponse;
import com.jaeychoi.omnime.app.api.controller.spec.ShiftScheduleApiSpec;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.shift.CreateShiftSchedules;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchResult;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftDay;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftScheduleBatch;
import com.jaeychoi.omnime.domain.schedule.shift.SkippedShift;

import lombok.RequiredArgsConstructor;

/**
 * 개인 근무 여러 날을 한 번에 만든다(개인 근무 서버 설계 5-2). 날마다 평범한 개인 일정 하나다 — 고친 뒤로는 일정 끝점
 * ({@code /v1/schedules})을 그대로 쓴다. 하루 만들기도 이것을 날 하나로 부른다.
 *
 * <p>캘린더 동기화용 묶음 끝점({@code POST /v1/schedules/batch})을 쓰지 않는 까닭: 그쪽은 항목마다 따로 거절하고 외부 짝 중복을 보는
 * 다른 규칙이다. 근무는 "종류 하나 · 시간대 · 상한 · 같은 날 같은 시간대"라는 규칙을 가진다.
 */
@RequiredArgsConstructor
@RestController
public class ShiftScheduleController implements ShiftScheduleApiSpec {

    private final CreateShiftSchedules createShiftSchedules;
    private final ScheduleNotes scheduleNotes;

    /** 응답은 커밋 뒤에 만든다. 막 만든 근무에는 하위 작업·완료 기록·공유가 없다. */
    @Override
    @PostMapping("/v1/categories/{categoryId}/shift-schedules")
    public ResponseEntity<CreateShiftSchedulesResponse> create(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID categoryId,
            @Valid @RequestBody CreateShiftSchedulesRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ShiftBatchResult result = createShiftSchedules.create(
                userId,
                new ShiftScheduleBatch(
                        categoryId,
                        request.timezone(),
                        request.title(),
                        request.location(),
                        scheduleNotes.accepted(userId, request.description(), false),
                        request.reminderMinutesBeforeList(),
                        request.days().stream().map(ShiftDayRequest::toDay).toList()));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new CreateShiftSchedulesResponse(
                        result.created().stream()
                                .map(schedule -> ScheduleResponse.from(schedule, null)
                                        .withShift(PersonalShiftResponse.of(schedule.personalShift(), null)))
                                .toList(),
                        result.skipped().stream().map(SkippedShiftResponse::of).toList()));
    }

    /**
     * @param timezone 벽시계 시각을 순간으로 바꾸는 시간대(IANA, 예 "Asia/Seoul"). 서버는 짐작하지 않는다
     * @param title 비우면 그 순간의 종류 이름("근무")을 저장한다. 모든 날에 같은 제목이다
     * @param description 메모. 길이는 요금제(limits.maxNotesLength)로 막는다(402 SCHEDULE_NOTES_LIMIT)
     * @param reminderMinutesBeforeList 모든 날에 같은 미리 알림
     * @param days 넣을 날(1개 이상, 최대 limits.maxShiftDaysPerBatch). 같은 날 다른 시간대는 여러 줄로 보낸다
     */
    public record CreateShiftSchedulesRequest(
            @NotBlank String timezone,
            @Size(max = 255) String title,
            @Size(max = 255) String location,
            String description,
            List<Integer> reminderMinutesBeforeList,
            @NotEmpty List<@NotNull @Valid ShiftDayRequest> days) {}

    /**
     * 근무 하루.
     *
     * @param start 이날만 바꾼 시작("HH:mm"). 비우면 시간대의 시작
     * @param end 이날만 바꾼 끝("HH:mm"). 비우면 시간대의 끝. 시작보다 이르면 다음 날이다
     */
    public record ShiftDayRequest(
            @NotNull LocalDate date,
            @NotNull UUID shiftTypeId,
            @JsonFormat(pattern = "HH:mm") LocalTime start,
            @JsonFormat(pattern = "HH:mm") LocalTime end) {

        ShiftDay toDay() {
            return new ShiftDay(date, shiftTypeId, start, end);
        }
    }

    /**
     * @param created 만든 근무(날짜·시작 차례). 일정 상세와 같은 모양이고 {@code shift}가 실린다
     * @param skipped 같은 날 같은 시간대가 이미 있거나 요청 안에 두 번 와서 뺀 날. 없으면 빈 배열이다
     */
    public record CreateShiftSchedulesResponse(List<ScheduleResponse> created, List<SkippedShiftResponse> skipped) {}

    /** @param reason {@code ALREADY_EXISTS} */
    public record SkippedShiftResponse(LocalDate date, UUID shiftTypeId, String code, String reason) {

        static SkippedShiftResponse of(SkippedShift skipped) {
            return new SkippedShiftResponse(skipped.date(), skipped.shiftTypeId(), skipped.code(), skipped.reason());
        }
    }
}
