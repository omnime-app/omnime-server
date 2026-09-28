package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AiConversationController.AiConversationTurnResponse;
import com.jaeychoi.omnime.support.common.CursorPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Interpretation", description = "텍스트·이미지에서 일정 초안을 추출하는 AI 해석")
public interface AiConversationApiSpec {

    @Operation(
            summary = "지금의 AI 대화",
            description =
                    """
                    지금의 AI 대화를 **새 턴부터** 돌려준다. 대화 표는 따로 없고 **요청 하나가 한 턴**이다.

                    **어디서부터가 지금의 대화인가** (부를 때마다 사용자 시간대(`timezone`)로 새로 잰다)
                    - 기본은 오늘 0시부터다.
                    - 자정을 넘겨 이어진 대화는 한 대화다: 오늘의 첫 턴(오늘 턴이 없으면 지금)과 **1시간 안**에 보낸 어제의 턴이 있으면
                      그 턴부터이고, 그 앞의 턴도 같은 식으로 1시간 안이면 계속 이어 붙인다. 간격이 1시간 이상인 곳에서 끊긴다.
                    - 어제 0시보다 앞으로는 가지 않는다.
                    - 예(서울): 23:50·00:05 → 둘 다. 23:50만 있고 00:10에 열면 → 23:50. 22:00만 있고 00:10에 열면 → 빈 목록.
                      21:00·23:30·00:20 → 23:30과 00:20.
                    - 간격(1시간)은 서버 설정(`ai.conversation.continuation-gap`)이다.

                    지난 대화 목록은 없다. 지난 요청은 기록(`GET /v1/interpretation-jobs`)에 있다.

                    **턴이 되는 요청**: AI 화면에서 보낸 글·사진·음성·함께 고른 메모(기다리는 묶음 `WAITING`과 한도로 붙잡힌
                    `HELD`도 든다)와 일정 화면의 ✦ AI 분석(`POST /v1/schedules/{id}/analysis`).
                    **턴이 아닌 요청**: 공유하기, 연동 메신저, 하위 작업 나누기, 다시 보내기(기록 화면의 일이다).

                    한 턴에는 보낸 말(`messages`, 보낸 차례)과 그 답이 있다. 답의 **문장은 싣지 않는다** — "3개를 찾았어요"·
                    "두 말을 함께 보고"·"일정을 찾지 못했어요"는 앱이 `status`·`failureReason`·말 수·제안 수·`truncated`로 만든다.

                    - `status`: WAITING · PENDING · RUNNING · DONE · NO_SCHEDULE · FAILED · HELD
                    - `failureReason`: 제안 없이 끝난 이유(NO_SCHEDULE · FAILED일 때). 그 밖에는 null
                    - `resetsAt`: 한도가 다시 차는 때. `HELD`일 때만 있고 보관함 목록(`GET /v1/schedule-interpretations/held`)의 값과 같다
                    - `analysis`: ✦ AI 분석 턴에만 있다. `title`은 그 일정의 **지금** 제목이고 부른 사람이 보는 모습이다(함께 편집하는
                      사람도 같다). 일정이 지워졌거나 이제 볼 수 없으면 `title`이 null이다
                    - `truncated`: 답이 찾은 것이 내민 제안보다 많았다
                    - `proposals`: 이 요청이 낳은 제안 **전부**다. 상태를 가리지 않는다(확인 대기·수락·거절·밀려난 것 모두) —
                      모양은 `GET /v1/interpretation-jobs/{id}/proposals`와 같다

                    한 페이지는 10턴이다. `nextCursor`를 `cursor`로 넘겨 더 오래된 턴을 받는다. 총 개수는 세지 않는다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공. 지금의 대화에 턴이 없으면 빈 content")
    @ApiResponse(responseCode = "400", description = "우리가 만든 형식이 아닌 커서")
    CursorPage<AiConversationTurnResponse> today(Jwt accessToken, String cursor);
}
