package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AiConversationController;
import com.jaeychoi.omnime.app.api.controller.AiConversationController.AiConversationTurnResponse;
import com.jaeychoi.omnime.support.common.CursorPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Interpretation", description = "텍스트·이미지에서 일정 초안을 추출하는 AI 해석")
public interface AiConversationApiSpec {

    @Operation(
            summary = "AI 대화 (최근 30일, 커서 페이지)",
            description =
                    """
                    AI 대화를 **새 턴부터** 한 페이지 10턴씩 돌려준다. 대화 표는 따로 없고 **요청 하나가 한 턴**이다.

                    **범위와 페이지** (2026-10-28)
                    - 사용자 시간대(`timezone`)로 **30일 전 0시부터** 지금까지의 턴이다. 그보다 오래된 턴은 대화에서 빠진다(요청 기록
                      `GET /v1/interpretation-jobs`에는 남는다).
                    - **커서 페이지다.** 첫 요청은 `cursor` 없이 — 가장 새 10턴과 `nextCursor`가 온다. 위로 올리면 받은 `nextCursor`를
                      그대로 `cursor`로 보내 그 바로 앞의 10턴을 받는다. 커서는 마지막 턴의 id(UUIDv7)라 사이에 새 턴이 생겨도
                      겹치거나 빠지지 않는다. 30일 끝에 닿으면 `hasNext` false, `nextCursor` null이다. 우리가 만든 커서가 아니면 400이다.

                    **턴이 되는 요청**: AI 화면에서 보낸 글·사진·음성·함께 고른 메모(기다리는 묶음 `WAITING`과 한도로 붙잡힌
                    `HELD`도 든다), 일정 화면의 ✦ 분석(`POST /v1/schedules/{id}/analysis`), **공유하기**(`source.kind` SHARE).
                    **턴이 아닌 요청**: 다시 보내기(원본 턴이 대화에 있다).

                    - `source`: 턴이 어디서 왔는지 `{kind, teamId, teamName, providerKey, roomName}` — `kind`는 APP·SHARE·ROOM이고
                      모임·방 칸은 ROOM 턴에만 있다. 앱은 SHARE를 "📎 공유한 글"로 줄여 그린다

                    한 턴에는 보낸 말(`messages`, 보낸 차례)과 그 답이 있다. 에이전트가 쓴 말 답은 `answer`에 싣는다. 말 답이 없는
                    턴(말 없이 끝난 턴·옛 턴)의 문장은 앱이 `status`·`failureReason`·말 수·제안 수·`truncated`로 만든다.

                    - `status`: WAITING · PENDING · RUNNING · DONE · NO_SCHEDULE · FAILED · HELD
                    - `failureReason`: 제안 없이 끝난 이유(NO_SCHEDULE · FAILED일 때). 그 밖에는 null. 이어 찾은 턴에서 사진을 다시 볼 수
                      없었으면 PHOTO_UNAVAILABLE
                    - `resetsAt`: 한도가 다시 차는 때. `HELD`일 때만 있고 보관함 목록(`GET /v1/schedule-interpretations/held`)의 값과 같다
                    - `analysis`: ✦ AI 분석 턴에만 있다. `title`은 그 일정의 **지금** 제목이고 부른 사람이 보는 모습이다(함께 편집하는
                      사람도 같다). 일정이 지워졌거나 이제 볼 수 없으면 `title`이 null이다
                    - `truncated`: 답이 찾은 것이 내민 제안보다 많았다
                    - `proposals`: 이 요청이 낳은 제안 **전부**다. 상태를 가리지 않는다(확인 대기·수락·거절·밀려난 것 모두) —
                      모양은 `GET /v1/interpretation-jobs/{id}/proposals`와 같다. 앞 턴의 대기 중인 새 일정을 고쳐 말하면("아니
                      4시로") 고친 제안은 새 턴의 것이고, 앞 턴의 옛 제안은 `status` CORRECTED에 `correctedById`로 그것을 가리킨다 —
                      "고쳐졌어요"로 접는다
                    - `view`: 달력에 물은 말("10월 6일 일정 뭐 있어?", "이번 주 남은 할 일", "다음 치과 언제야?")의 답. 묻지 않은
                      턴에는 null이다. 아래에 따로 적는다
                    - `dismissed`: 이 턴이 닫은 앞 턴의 **대기 중인 새 일정 카드** `[{proposalId, title}]`. 없으면 빈 배열이다.
                      "그거 넣지 마"·"치과는 취소"가 앞 턴 번호로 아직 넣지 않은 카드를 가리키면, 사용자가 그 카드의 "무시"를 누른
                      것과 같게 **묻지 않고 바로** 닫는다 — 앞 턴의 그 제안은 `status` REJECTED로 그대로 남고, 이 턴에 "‘치과’를
                      넣지 않았어요"를 그린다(`title`은 닫은 초안의 제목, 없으면 null). 닫기만 한 턴도 `status`가 DONE이고
                      `proposals`·`view`가 비어 있다 — NO_SCHEDULE이 아니다. 닫기와 추가·변경을 섞어 말하면 함께 든다.
                      그사이 그 카드를 수락했으면 닫지 않고 만들어진 일정의 취소 제안(확인 대기)을 내고, 이미 무시·고쳐진 카드면
                      번호를 버리고 이름·때로 찾는다. 닫을 카드가 그사이 정해져 아무것도 하지 않았으면 NO_SCHEDULE(NOTHING_TO_CHANGE)이다.
                      닫기만 한 턴은 결과 푸시를 보내지 않는다(대화 안에서 사용자가 한 일이다)
                    - `actions`: AI가 이 턴에 남긴 **확인 카드**(모임 만들기·고치기, 초대 링크, 가입 받기·거절, 멤버 내보내기, 모임
                      지우기). 상태를 가리지 않는다. 사용자가 누르기 전에는 아무 일도 일어나지 않았다 — 실행·거절은
                      `POST /v1/ai-actions/{id}/confirm`·`/decline`, [수정하기] 화면에서 저장했으면 `/done-in-app`. 없으면 빈 배열이다. 서버가 닫은 카드는 `DECLINED`에
                      `closedReason`(`SUPERSEDED`·`SIBLING_DONE`·`CANNOT_SUCCEED`·`DISMISSED`·`DONE_IN_APP`)·`closedMessage`가 붙는다
                    - `closedActions`: 이 턴이 같은 대상의 새 카드를 내거나 말로("그거 하지 마") 닫은 **앞 턴의 확인 카드** `[{actionId, kind, summary}]` —
                      "앞 카드를 닫았어요"를 그린다. 없으면 빈 배열이다
                    - `canContinue`(2026-11-02): [남은 일정 찾기]를 그릴지 — 사진이 붙은 이 요청에서 한 응답의 상한(15)을 넘어 남은 일정이
                      있고, 정상으로 끝났고(DONE), 아직 아무 요청도 이 턴을 이어 찾지 않았다(실패로 끝난 이어 찾기는 세지 않는다). 지난
                      턴이어도 참일 수 있다. 누르면 `POST /v1/schedule-interpretations`에 `continueFrom`(이 `requestId`)만 싣는다. 방 턴은 늘 false
                    - `continuesRequestId`: 이 턴이 [남은 일정 찾기]로 이어 찾은 앞 요청. 그 밖에는 null — 보낸 말풍선은 사진 수 + "남은 일정
                      찾기"로, 제안 없이 끝났으면 "사진에서 더 찾지 못했어요."로 그린다. 받은 뒤 사진이 지워졌으면 NO_SCHEDULE에
                      `failureReason` PHOTO_UNAVAILABLE이다

                    **달력에 물은 말의 답(`view`)**. AI는 물은 말을 **찾기 조건**으로만 옮기고, 일정은 서버가 달력에서 찾는다.
                    문장("10월 6일(월) 일정은 3개예요", "비어 있어요")은 앱이 이 값으로 쓴다. 보기도 AI 사용 한 번이다(요청의 한도
                    그대로, 더 깎지 않는다). 보기만 물은 턴은 맞은 일정이 없어도 `status`가 DONE이고 `proposals`가 비어 있다 —
                    NO_SCHEDULE이 아니다. 보기와 추가·변경을 섞어 말하면 한 턴에 `view`와 `proposals`가 함께 있다.
                    - `from`·`to`: 서버가 **실제로 찾은** 기간. 사용자 시간대의 날짜이고 반열린 구간 [from, to)다(하루면 to는 다음 날).
                      기간을 말하지 않았으면 오늘 하루, 최대 366일이다. 앱의 "N개 더 보기"는 AI를 다시 부르지 않고
                      `GET /v1/ai-conversation/{requestId}/view/items`로 연다 — 서버가 이 기간과 아래 조건을 다시 적용한다
                    - `kinds`: 거른 성격(PLAIN · TODO · CHALLENGE · ANNIVERSARY · ITINERARY). 빈 배열이면 전부이고 종류 없는 일정도 든다.
                      성격은 보는 사람이 보는 종류의 것이다 — 내 일정은 내 종류, 함께하는 일정은 소유자 종류
                    - `query`: 제목에 든 말(대소문자를 가리지 않는 부분 일치). 없으면 null
                    - `status`: OPEN(남은 것) · DONE(끝낸 것) · null. 값이 있으면 체크가 붙는 성격(TODO · CHALLENGE)만 든다
                    - `next`: "다음 ~ 언제야" — 지금부터 366일 안에서 처음 맞는 회차 하나다(지금 진행 중인 회차도 든다). `total`은 1이나 0
                    - `total`: 맞은 회차 전부의 수. `items`보다 많으면 "N개 더 보기"
                    - `items`: 앞의 **5개**, 회차 시작 순. 내 일정과 함께하는 일정(보기만 하는 자리도)이 들고, 반복 일정은 회차마다
                      한 줄이다 — 달력과 같다. 값은 **지금** 값이다(부른 사람이 보는 모습, 옮긴 회차는 옮긴 시각, 이 회차만 바꾼
                      이름). `number`는 답을 낸 때의 차례(1부터)이고 **줄의 일정이 지워지거나 이제 볼 수 없거나 그 회차가 지워지면
                      그 줄만 빠지고 남은 줄의 번호는 그대로다** — "2번 4시로"가 계속 같은 일정을 가리킨다.
                      `occurrenceDate`는 회차가 여럿인 일정(반복·며칠째 기념일)의 **원래 날짜**(완료·편집의 키)이고 그 밖에는 null.
                      `endAt`은 끝이 없는 일정이면 null. `categoryKind`는 보는 사람이 보는 성격(없으면 null).
                      `done`은 TODO · CHALLENGE에서만 true/false(달력의 체크와 같은 완료 기록)이고 그 밖에는 null

                    한 페이지는 10턴이다. `nextCursor`를 `cursor`로 넘겨 더 오래된 턴을 받는다. 총 개수는 세지 않는다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공. 지금의 대화에 턴이 없으면 빈 content")
    @ApiResponse(responseCode = "400", description = "우리가 만든 형식이 아닌 커서")
    CursorPage<AiConversationTurnResponse> today(Jwt accessToken, String cursor);

    @Operation(
            summary = "보기 답의 \"N개 더 보기\"",
            description =
                    """
                    달력에 물은 말의 답(`view`)이 찾은 조건 — 기간·성격·이름·해냈는지 — 을 **서버가 다시 적용해** 맞은 회차 전부를
                    시각 순으로 20개씩 준다. AI를 부르지 않는다. 앱의 "N개 더 보기"는 언제나 이것을 연다 — 달력 목록 API는 기간만 받아
                    대화의 목록과 어긋나고 받는 기간의 상한도 다르다.

                    - 값은 **지금** 값이다. 답을 낸 뒤 넣거나 지운 일정도 반영된다. 그래서 첫 줄들이 대화의 `items`와 다를 수 있다
                    - **번호(`number`)는 없다.** 번호는 대화에 보인 앞의 5줄에만 있다("2번 4시로")
                    - "다음 ~ 언제야"(`next`)의 답이면 지금부터 처음 맞는 하나다
                    - 줄의 칸은 대화의 `view.items`와 같다(번호만 빠진다)

                    `nextCursor`를 `cursor`로 넘겨 다음 20개를 받는다. 조건을 매번 다시 적용하므로 그 사이 일정이 바뀌면 줄이 한두 칸
                    밀릴 수 있다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공. 맞은 것이 없으면 빈 content")
    @ApiResponse(responseCode = "400", description = "우리가 만든 형식이 아닌 커서")
    @ApiResponse(responseCode = "404", description = "내 요청이 아니거나, 달력에 물은 답이 없는 요청")
    CursorPage<AiConversationController.AiConversationViewMatchResponse> viewItems(
            Jwt accessToken, UUID requestId, String cursor);
}
