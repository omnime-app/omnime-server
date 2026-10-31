package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.ShiftScheduleController.CreateShiftSchedulesRequest;
import com.jaeychoi.omnime.app.api.controller.ShiftScheduleController.CreateShiftSchedulesResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Shift", description = "개인 근무 — 근무 종류에 근무를 여러 날 한 번에 넣기")
public interface ShiftScheduleApiSpec {

    @Operation(
            summary = "근무 여러 날 만들기",
            description =
                    """
                    근무 종류(type SHIFT)에 근무를 여러 날 한 번에 넣는다. 날마다 개인 일정 하나이고, 고른 근무 시간대의 약칭·이름·색을
                    값으로 복사해 응답의 shift에 싣는다(시간대를 나중에 고쳐도 그대로). 하루 만들기도 days 하나로 부른다.
                    시각: start·end를 비우면 시간대의 시각, 끝이 시작보다 이르면 다음 날 끝난다. timezone으로 순간을 만든다(서머타임으로
                    없는 시각이면 뒤로 민다). 반복은 없다. title을 비우면 그 순간의 종류 이름이다.
                    같은 날 같은 시간대가 이미 있거나 요청 안에 두 번 오면 그것만 빼고 나머지를 만들고 skipped(reason ALREADY_EXISTS)로
                    돌려준다 — 다시 보내도 두 벌이 생기지 않는다. 다른 시간대면 같은 날 여럿이 된다. 시간이 겹치는 것은 막지 않는다.
                    종류·시간대·날 수가 하나라도 틀리면 아무것도 만들지 않는다. 한 트랜잭션이다.
                    """)
    @ApiResponse(responseCode = "201", description = "created(날짜·시작 차례)와 skipped")
    @ApiResponse(
            responseCode = "400",
            description = "CATEGORY_NOT_SHIFT(근무 종류가 아님) · SHIFT_TYPE_NOT_FOUND(그 종류의 시간대가 아님, details[].date) ·"
                    + " SHIFT_BATCH_LIMIT(days가 limits.maxShiftDaysPerBatch 초과, details[0].limit) ·"
                    + " SHIFT_TIME_INVALID(이날만 바꾼 시작=끝) · 형식 오류(days 비었음 등)")
    @ApiResponse(responseCode = "402", description = "SCHEDULE_NOTES_LIMIT — 메모가 요금제 한도를 넘음")
    @ApiResponse(responseCode = "404", description = "CATEGORY_NOT_FOUND — 내 종류가 아님")
    ResponseEntity<CreateShiftSchedulesResponse> create(
            Jwt accessToken, UUID categoryId, CreateShiftSchedulesRequest request);
}
