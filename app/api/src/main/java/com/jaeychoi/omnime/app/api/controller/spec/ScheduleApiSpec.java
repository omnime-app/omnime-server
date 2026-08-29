package com.jaeychoi.omnime.app.api.controller.spec;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.ScheduleController.CreateScheduleRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleCursorPageResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleSummaryResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.UpdateScheduleRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Schedule", description = "확정 일정 생성·조회·수정·삭제")
public interface ScheduleApiSpec {

    @Operation(summary = "일정 생성", description = "확정 일정을 만든다.")
    @ApiResponse(responseCode = "201", description = "생성 성공")
    ResponseEntity<ScheduleResponse> create(Jwt accessToken, CreateScheduleRequest request);

    @Operation(summary = "일정 커서 페이지 조회", description = "정렬은 startAt ASC, id ASC로 고정이다. cursor가 있으면 from은 무시한다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    ScheduleCursorPageResponse list(Jwt accessToken, OffsetDateTime from, String cursor, int limit);

    @Operation(
            summary = "기간 내 일정 조회",
            description =
                    "월간 캘린더 그리드용. from~to 기간과 겹치는 일정을 페이지 메타 없이 전부 반환한다. 둘 다 필수다. 반복 일정은 계열이 아직 끝나지 않았으면 첫 회차가 기간보다 앞서도 포함하며, 회차로 펼치지 않고 계열 행을 한 번만 돌려준다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "to가 from보다 앞서거나 기간이 허용 범위를 초과함")
    List<ScheduleSummaryResponse> range(Jwt accessToken, OffsetDateTime from, OffsetDateTime to);

    @Operation(summary = "일정 상세 조회", description = "일정 하나를 id로 조회한다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 일정이거나 존재하지 않음")
    ScheduleResponse detail(Jwt accessToken, UUID id);

    @Operation(summary = "일정 수정", description = "준 필드만 바꾼다.")
    @ApiResponse(responseCode = "200", description = "수정 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 일정이거나 존재하지 않음")
    ScheduleResponse update(Jwt accessToken, UUID id, UpdateScheduleRequest request);

    @Operation(summary = "일정 삭제", description = "일정을 지운다.")
    @ApiResponse(responseCode = "204", description = "삭제 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 일정이거나 존재하지 않음")
    ResponseEntity<Void> delete(Jwt accessToken, UUID id);
}
