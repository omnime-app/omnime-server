package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.InterpretationController;
import com.jaeychoi.omnime.app.api.controller.InterpretationController.InterpretationRequest;
import com.jaeychoi.omnime.app.api.controller.InterpretationJobResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Interpretation", description = "텍스트·이미지에서 일정 초안을 추출하는 AI 해석")
public interface InterpretationApiSpec {

    @Operation(
            summary = "일정 해석 접수",
            description =
                    """
                    텍스트·이미지 객체 키·메모장 메모에서 일정 초안을 추출하도록 해석 잡을 만들어 대기열에 싣는다. 셋은 각각 선택이지만 적어도 하나는 있어야 한다.
                    응답은 즉시 돌아오고 해석은 워커가 뒤에서 처리한다. 결과는 GET /v1/interpretation-jobs/{id}로 조회한다.
                    이미지는 읽기 주소가 아니라 POST /v1/assets/upload-url이 돌려준 objectKey로 넘긴다 — 읽기 주소는 만료되므로 재시도 시점에 이미 죽어 있을 수 있다.

                    **memoIds**: 함께 보낼 메모장 메모(중복은 한 번으로, 최대 limits.maxMemos개). **보내면 메모장에서 빠진다** —
                    한도를 다 써서 402로 붙잡혀도 마찬가지이고, 그 글은 보관함(held)의 messages[].memos에 남는다. 하나라도 메모장에 없으면
                    (다른 기기에서 먼저 보냄·두 번 누름) 아무것도 빼지 않고 409 MEMO_ALREADY_SENT이며 한도도 깎지 않는다.
                    메모는 적은 때(writtenAt)를 기준으로 읽힌다 — 9월 20일에 적은 "내일"은 9월 21일이다.

                    **글자 수**: 적은 text와 고른 메모의 글을 합쳐(UTF-16 단위) limits.maxInterpretationTextLength를 넘으면
                    402 INTERPRETATION_TEXT_LIMIT다. 메모를 빼기 전에 잰다. source=voice면 받아쓴 text는 세지 않는다(앱이
                    limits.voiceCharacters로 막는다) — 함께 고른 메모는 센다.

                    **clientMessageId**(선택): 앱이 보내기 전에 만든 UUID. 응답을 못 받아 같은 말을 같은 id로 다시 보내면 새 요청을
                    만들지 않고 처음 요청을 그대로 돌려준다(202, 같은 jobId) — 한도를 다시 깎지 않고, 이미 빠진 메모 때문에 409가
                    나지도 않고, 글자 수도 다시 재지 않는다. 처음 요청이 보관함에 붙잡혔다면 다시 보낸 요청도 같은 402다.
                    동시에 두 번 보내도 요청은 하나다.

                    **AI가 앞의 요청을 읽는 중이면 줄을 선다**: 앱 안에서 보낸 말(source 없음·voice)은 한 사람씩 하나씩, 보낸 차례로
                    읽힌다. 앞의 요청이 아직 대기·실행 중이면 이 말은 곧바로 읽히지 않고 기다리는 묶음에 모인다 — 응답의 status가
                    WAITING이고 jobId는 그 묶음이다. 이미 기다리는 묶음이 있으면 거기 붙고(같은 jobId, 한도를 깎지 않는다), 없으면
                    새 묶음이 생기며 그때 한도 한 칸을 깎는다(없으면 402로 보관함에 붙잡는다). 붙이면 묶음의 글자 수가
                    limits.maxInterpretationTextLength를 넘거나 문(글·사진과 voice)이 다르면 새 묶음이 된다. 앞의 요청이 끝나면
                    가장 먼저 생긴 묶음이 PENDING이 되어 묶음째 한 번에 읽힌다(모델 호출 한 번). 한가하면 기다리지 않고 곧바로
                    PENDING이다. 공유하기(source=share)는 줄을 서지 않는다.

                    **mentions**(선택): AI 대화 입력창에서 @로 고른 모임(kind=TEAM)·#으로 고른 일정(kind=SCHEDULE). 글은 친 그대로
                    보내고 이름표가 text의 어느 자리인지(start·length, UTF-16)만 싣는다. 반복 일정의 한 회차면 occurrenceDate. 모임·일정은
                    종류마다 5개까지(한 일정을 여러 모임에, "#일정1 #일정2 날짜 바꿔 줘")이고, 글 밖을 가리키거나 서로 겹치거나 같은 것을
                    두 번 고르면 400이다. 고른 것이 지금도 있는지·내가
                    볼 수 있는지는 여기서 보지 않는다. 고른 말은 기다리는 묶음에 붙지 않고 제 묶음이 된다(묶음마다 한도 한 칸).
                    대화·보관함의 messages[].mentions로 그대로 돌려준다.
                    고른 일정은 변경·취소의 대상으로 못 박힌다(다른 일정을 찾아 대신하지 않는다 — 고칠 수 없으면 제안이 되지
                    않는다). 고른 모임이 있으면 새 일정은 모임마다 모임 제안 하나가 된다(team 꼬리표, 요청한 사람만 본다,
                    받아들이기는 POST /v1/teams/{teamId}/proposals/{id}/accept). 고른 모임 중 지금 모임 일정을 만들 수 있는 것이 없으면
                    새 일정은 개인 일정이 되지 않고 빠진다 — 남는 것이 없으면 failureReason TEAM_UNAVAILABLE.

                    **device**(선택): 기기 문맥 — 기기에만 있는 지금 값. Omni가 읽고(get_settings) 바꾸는 카드(kind=settings)를 낼 때
                    쓴다. 지금은 settings 한 몫: themeId(기본 테마는 standard, 64자까지)·textStep(0~6)·weekStart(MONDAY|SUNDAY|SATURDAY)·
                    coloredWeekends(SATURDAY·SUNDAY 중, 없으면 [])·holidaysVisible·timezoneFollowsDevice. settings를 보내면 여섯 칸이
                    모두 있어야 하고, 고를 수 없는 값은 400이다. 모르는 칸은 버린다. 말과 함께 남아 늦게 도는 턴·재시도도 그때의 값을
                    읽는다. 싣지 않으면 Omni는 기기 설정을 모른다고 답하고 기기 설정을 바꾸는 카드를 내지 않는다.

                    **continueFrom**(선택, 2026-11-02): [남은 일정 찾기] — 대화 턴의 `canContinue`가 참인 요청의 id(`requestId`). 사진에 일정이 한
                    응답의 상한(15)보다 많아 남은 것을 **앞 턴이 만든 데 이후만** 다시 찾는다. 있으면 text·objectKeys·memoIds·mentions는 비어야
                    한다(아니면 400). 서버가 앞 요청의 글·메모·고른 것과 사진을 다시 읽는다. 새 요청의 messages는 글 없이 사진 수만 있고, 대화 턴의
                    `continuesRequestId`가 앞 요청을 가리킨다. 보통 요청과 같이 한도 한 칸이고 다 썼으면 402로 붙잡힌다. clientMessageId 규칙도 같다.
                    받을 수 없으면 요청을 만들지 않고 한도도 깎지 않는다 — 내 요청이 아니거나 없음 404, 이어 찾을 기준이 없음(다 만들었거나 사진이
                    없었거나 정상으로 끝나지 않음) 409 CONTINUATION_NOT_AVAILABLE, 이미 이어 찾음(두 번 누름·두 기기, 붙잡힌 것도 한 번이다. 실패로
                    끝난 이어 찾기만 자리를 비운다) 409 ALREADY_CONTINUED, 앞 요청의 사진을 다시 볼 수 없음 409 PHOTO_UNAVAILABLE.
                    """)
    @ApiResponse(responseCode = "202", description = "해석 접수됨(PENDING) 또는 기다리는 묶음에 모임(WAITING)")
    @ApiResponse(
            responseCode = "400",
            description =
                    "텍스트·이미지·메모가 모두 비어 있거나, 메모를 요금제의 메모 수보다 많이 골랐거나, 이름표가 글 밖을 가리키거나 겹치거나 같은 것을 두 번·한 종류를 5개 넘게 골랐음, continueFrom을 글·사진·메모·이름표와 함께 보냄")
    @ApiResponse(
            responseCode = "402",
            description = "글자 수 초과(INTERPRETATION_TEXT_LIMIT) 또는 이번 달 한도를 다 써서 보관함에 붙잡음(MONTHLY_INTERPRETATION_LIMIT)")
    @ApiResponse(responseCode = "404", description = "continueFrom이 내 요청이 아니거나 없음")
    @ApiResponse(
            responseCode = "409",
            description =
                    "고른 메모 중 하나라도 메모장에 없음(MEMO_ALREADY_SENT). 아무것도 빼지 않았다. continueFrom을 이어 찾을 수 없음(CONTINUATION_NOT_AVAILABLE·ALREADY_CONTINUED·PHOTO_UNAVAILABLE) — 요청을 만들지 않았고 한도도 그대로다")
    ResponseEntity<InterpretationJobResponse> interpret(Jwt accessToken, InterpretationRequest request);

    @Operation(
            summary = "보관함",
            description =
                    """
                    무료 한도를 다 써서 붙잡아 둔 요청. 올린 사진과 쓴 문장을 그대로 들고 있다.
                    messages는 보낸 말이다 — 보낸 차례이고 말마다 text·imageCount·memos·sentAt·clientMessageId를 든다.
                    resetsAt은 사용자 시간대 기준 다음 달 1일이다 — 앱이 계산하면 어긋난다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    InterpretationController.HeldInterpretationsResponse held(Jwt accessToken, UUID cursor, Integer size);

    @Operation(
            summary = "보관함 요청 다시 보내기",
            description =
                    """
                    붙잡아 둔 요청 하나를 다시 흘려보낸다. **한도가 있어야 한다** — 없는 동안 풀어 봐야
                    곧바로 다시 붙잡히므로 402로 막는다. 자동으로 풀리지는 않는다: 달이 바뀌어도
                    사용자가 눌러야 움직인다.
                    앱 안에서 보낸 요청을 AI가 앞의 요청을 읽는 동안 풀면 status가 WAITING이다 — 한도는 지금 깎고, 앞의 것이
                    끝나면 차례대로 읽힌다.
                    """)
    @ApiResponse(responseCode = "202", description = "다시 큐에 실렸다")
    @ApiResponse(responseCode = "402", description = "이번 달 한도가 남아 있지 않다")
    @ApiResponse(responseCode = "404", description = "그런 보류 요청이 없다")
    ResponseEntity<InterpretationJobResponse> resume(Jwt accessToken, UUID id);

    @Operation(summary = "보관함 요청 버리기", description = "한도와 무관하게 언제나 지울 수 있다.")
    @ApiResponse(responseCode = "204", description = "지웠거나 이미 없다")
    ResponseEntity<Void> discard(Jwt accessToken, UUID id);
}
