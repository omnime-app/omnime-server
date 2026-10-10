package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.ScheduleEditHistoryController.ScheduleEditHistoryResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Schedule", description = "확정 일정 생성·조회·수정·삭제")
public interface ScheduleEditHistoryApiSpec {

    @Operation(
            summary = "일정의 수정 기록",
            description =
                    """
                    공유 일정·모임 일정에서 누가 언제 무엇을 무엇에서 무엇으로 바꿨는지, **새것부터**. 저장한 수정 하나가 한 줄이다.

                    **읽는 사람**: 일정에 함께하는 사람 — 소유자(모임 일정은 만든 사람)와 멤버(공유 일정은 자리와 상관없이, 모임 일정은
                    참여자 — "참여자도 수정할 수 있어요"가 꺼져 체크만 하는 참여자도). 모임 일정을 참여하지 않고 보는 자리(참여 요청에 답하지 않음·신청함·보기만 하는 모임장)는 403
                    `SCHEDULE_PARTICIPANT_ONLY`, 볼 수 없는 일정은 404다.

                    **남는 것**: 제목·날짜와 시각·장소·메모(바뀌었다는 것만, 글은 남기지 않는다)·반복·성격·코스(바뀌었다는 것만)·
                    하위 작업 목록·한 회차만 바꾸기·모임 일정의 "참여자도 수정할 수 있어요". 소유자의 수정도, AI 제안을 수락해 바뀐 것도 남는다. **남지 않는 것**: 완료 체크·
                    하위 작업 체크·각자의 알림·각자의 종류·색. 함께 보는 동안(모임 일정이거나 함께하는 사람이 있을 때)의 수정만 남고,
                    만든 줄(`CREATED`)은 이 기능이 나간 뒤 만든 일정에 하나 있다.

                    **가린 칸**: 소유자가 나에게 가린 메모·장소·하위 작업의 변경은 빠진다(그것만 바꾼 줄은 줄째로 빠진다).

                    **차단**: 고친 사람의 이름·사진은 다른 사람 줄과 같이 가린다 — 내가 차단한 사람은 `blocked: true`에 이름·사진이
                    null, 나를 차단한 사람은 이름·사진만 null.

                    **기록이 생기기 전의 일정**: 기록이 한 줄도 없고 "마지막 수정"이 있으면 그것을 `kind: LAST_EDIT` 한 줄(바뀐 칸 없음,
                    `id` null)로 준다. 상세의 `lastEdit`은 그대로다.
                    """)
    @ApiResponse(responseCode = "200", description = "새것부터 한 페이지")
    @ApiResponse(responseCode = "400", description = "커서가 이 서버의 것이 아니거나 limit이 1~100 밖이다")
    @ApiResponse(responseCode = "403", description = "모임 일정을 참여하지 않고 보는 자리 (code SCHEDULE_PARTICIPANT_ONLY)")
    @ApiResponse(responseCode = "404", description = "볼 수 없는 일정이거나 존재하지 않음")
    ScheduleEditHistoryResponse editHistory(
            Jwt accessToken,
            UUID id,
            @Parameter(description = "앞 페이지의 nextCursor. 비우면 첫 페이지") String cursor,
            @Parameter(description = "한 페이지 줄 수(1~100, 기본 20)") int limit);
}
