package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.ScheduleConflictController.ScheduleConflictsRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleConflictController.ScheduleConflictsResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Schedule conflicts", description = "겹치는 내 일정 — 어떤 시간에 이미 있는 내 일정")
public interface ScheduleConflictApiSpec {

    @Operation(
            summary = "겹치는 내 일정",
            description = "보낸 시간에 겹치는 내 일정(내가 만든 것 + 공유받아 함께하는 것 + 참여 중인 모임 일정)의 회차를 시작 순으로"
                    + " 돌려준다. 시간만 보내므로 만들기 화면(아직 없는 일정)·다시 묻기(바뀐 시간)·요청 상세가 모두 이것을 쓴다."
                    + " 빼는 것: excludeScheduleId(확인하는 그 일정 자신)·할 일(성격 TODO)·취소된 일정·숨긴 모임 일정·내가 빠진 모임 일정"
                    + " 회차·지운 회차. 공휴일은 일정이 아니라 없다. 겹침은 반열린 구간이라 끝 = 시작은 겹치지 않는다. 하루 종일 일정은 그"
                    + " 일정 시간대의 날 전부로 재고 allDay=true로 나간다. 길이 없는 일정(시각 하나)은 그 순간이 안에 있으면 겹치고"
                    + " overlapMinutes는 0이다. 반복(recurrence)이면 지금(시작이 더 늦으면 시작)부터 반복 끝과 앞으로 92일(회차 조회"
                    + " /v1/schedules/occurrences의 상한과 같은 설정) 중 이른 때까지의 회차 전부와 견준다. 반복하지 않으면 그 시간"
                    + " 하나(92일보다 뒤여도)다. 내 일정 한 회차는 한 번만 든다 — at은 처음 겹친 회차의 날(사용자 시간대), overlapMinutes는 그"
                    + " 회차와 겹친 분. checkedUntil은 실제로 확인한 끝이다. 50개까지, 넘으면 truncated=true. 날은 사용자 프로필 시간대에서"
                    + " 센다. timezone이 없으면 프로필 시간대로 종일을 잰다.")
    @ApiResponse(responseCode = "200", description = "확인 성공(없으면 conflicts가 빈 배열)")
    @ApiResponse(
            responseCode = "400",
            description = "startAt 없음 · 종일이 아닌데 endAt 없음 · endAt이 startAt보다 앞섬 · recurrenceEndAt이 startAt보다 앞섬"
                    + " · 반복하지 않는데 recurrenceEndAt · WEEKLY가 아닌데 recurrenceWeekdays · 요일이 1~7 밖 · timezone이 틀림")
    ScheduleConflictsResponse find(Jwt accessToken, ScheduleConflictsRequest request);
}
