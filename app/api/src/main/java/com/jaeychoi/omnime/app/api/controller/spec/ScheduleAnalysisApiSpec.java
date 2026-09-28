package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.ScheduleAnalysisController.ScheduleAnalysisResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Schedule", description = "확정 일정 생성·조회·수정·삭제")
public interface ScheduleAnalysisApiSpec {

    @Operation(
            summary = "일정 하나를 AI로 분석하기",
            description =
                    """
                    일정의 제목·시각·종류·장소·하위 작업과 메모를 읽어 쓸 만한 것을 **제안으로** 내민다(✦ AI 분석).
                    `POST /v1/schedules/{id}/steps/suggestions`(AI로 정리하기)를 대신한다.

                    - 메모 속 할 일 → 이 일정의 하위 작업 더하기(`ADD_STEPS`)
                    - 메모가 말하는 다른 일정("다음 미팅은 2주 뒤") → 새 일정(`CREATE`). 상대 날짜는 **이 일정의 날짜**로 푼다
                    - 메모와 어긋나는 제목·시각·장소·종류 → 이 일정 변경(`UPDATE`)

                    변경·하위 작업의 대상은 언제나 **이 일정 하나**다(찾지 않는다). 결과는 자동 모드여도 반영하지 않고 인박스의
                    확인 대기 제안으로 온다(`reviewReason: AUTOMATION_MODE`). 끝나면 SSE `interpretation.completed`가 나가고
                    기록의 `purpose`는 `ANALYZE`다. 내밀 것이 없었으면 `NO_SCHEDULE` + `failureReason: NOTHING_TO_CHANGE`다.

                    **고칠 수 있는 사람만 부른다** — 소유자이거나 함께 편집하는 사람(`EDITOR`). 한도는 **부른 사람** 것이고
                    제안도 부른 사람에게 간다. 함께 편집하는 사람은 그 제안을 수락할 수 있다(수락할 때 편집 자리를 다시 본다).

                    **메모가 비어 있어도 된다** — 제목만으로 분석한다. 메모가 **부른 사람의** 요금제 글자 수
                    (`limits.maxNotesLength`)보다 길면 막지 않고 앞에서부터 그만큼만 읽고, 읽은 글자 수를 `notesReadLength`에
                    싣는다(통째로 읽었으면 null). 그 사람에게 가린 메모·장소·하위 작업은 읽지 않는다.

                    같은 사람이 같은 일정을 이미 분석하고 있으면(대기·실행 중) 409 `ANALYSIS_IN_PROGRESS`이고 한도를 쓰지
                    않는다. 한도를 다 썼으면 요청은 보관함에 붙잡아 두고 402(`MONTHLY_INTERPRETATION_LIMIT`)다 — 글·사진 보내기와 같다.
                    """)
    @ApiResponse(responseCode = "202", description = "맡겼다. notesReadLength가 있으면 메모 앞부분만 읽었다")
    @ApiResponse(
            responseCode = "402",
            description = "이번 달 AI 일정 변환을 다 썼다 — 요청은 보관함에 붙잡아 두었다 (code MONTHLY_INTERPRETATION_LIMIT)")
    @ApiResponse(
            responseCode = "403",
            description = "고칠 수 없는 자리 — 보기만(`SCHEDULE_VIEW_ONLY`)·체크만(`SCHEDULE_CHECK_ONLY`) 가능하거나, 외부 캘린더에서 "
                    + "가져온 일정(`SCHEDULE_READ_ONLY`)")
    @ApiResponse(responseCode = "404", description = "볼 수 없는 일정이거나 존재하지 않음")
    @ApiResponse(responseCode = "409", description = "이 일정을 이미 분석하고 있다 (code ANALYSIS_IN_PROGRESS). 한도를 쓰지 않았다")
    ResponseEntity<ScheduleAnalysisResponse> analyze(Jwt accessToken, UUID id);
}
