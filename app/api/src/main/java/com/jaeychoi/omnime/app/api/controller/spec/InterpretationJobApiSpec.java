package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.InterpretationHistoryResponse;
import com.jaeychoi.omnime.app.api.controller.InterpretationJobController.RetryInterpretationRequest;
import com.jaeychoi.omnime.app.api.controller.InterpretationJobResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse;
import com.jaeychoi.omnime.support.common.CursorPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Interpretation", description = "텍스트·이미지에서 일정 초안을 추출하는 AI 해석")
public interface InterpretationJobApiSpec {

    @Operation(
            summary = "해석 잡 조회",
            description =
                    """
                    접수한 해석의 상태를 확인한다. status는 WAITING · PENDING · RUNNING · DONE · NO_SCHEDULE · FAILED · HELD다.
                    WAITING은 AI가 앞의 요청을 읽는 동안 보낸 말이 모여 기다리는 묶음이다. 앞의 것이 끝나면 저절로 PENDING이 되어 묶음째 한 번에 읽힌다.
                    DONE이면 interpretationId가 채워지고 그 값으로 AI 제안을 읽는다. NO_SCHEDULE은 실패가 아니라 입력에 일정이 없었다는 뜻이라 결과가 없고 다시 시도해도 같다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "없는 잡이거나 다른 사용자의 잡")
    InterpretationJobResponse get(Jwt accessToken, UUID id);

    @Operation(
            summary = "요청 기록 한 건 조회",
            description =
                    """
                    기록 목록의 한 줄과 같은 것을 id 하나로 돌려준다. 목록을 거치지 않고 상세를 여는 길이다 — 제안 카드처럼 requestId만 들고 있는 자리에서 같은 화면을 세울 수 있어야 한다.
                    GET /v1/interpretation-jobs/{id}와 다른 것이다. 그쪽은 업로드 직후의 폴링용이라 상태와 결과 id만 돌려준다.
                    무엇이 만들어졌는지는 여기에도 싣지 않는다. GET /v1/interpretation-jobs/{id}/proposals로 따로 가져간다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "없는 잡이거나 다른 사용자의 잡")
    InterpretationHistoryResponse detail(Jwt accessToken, UUID id);

    @Operation(
            summary = "AI 요청 기록 조회",
            description =
                    """
                    AI에 보낸 요청과 그 결과를 최신순으로 돌려준다. 요청 하나가 한 줄이고 그것이 낳은 제안이 함께 실린다.
                    사용자가 직접 넣은 요청(inputSource가 text · image)은 결과와 무관하게 전부 나온다 — 일정을 찾지 못한 요청도 사용자가 보낸 것이라 기록에 남는다.
                    연동 메신저에서 자동으로 읽은 요청은 일정을 찾은 것(DONE)만 나온다. 사용자가 보낸 적 없는 잡담은 기록에 오르지 않는다.
                    inputSource는 열린 키다. 직접 입력이면 모달리티 이름이고 연동에서 왔으면 제공자 키라, 앱이 모르는 값이 올 수 있다.
                    inputAssets는 그 요청이 올린 사진이다. 제안이 아니라 요청에 달려 있어, 일정을 찾지 못한 요청에서도 무엇을 올렸는지 볼 수 있다.
                    제안 본문은 싣지 않는다. 목록은 근거와 scheduleCount까지이고, 무엇이 만들어졌는지는 GET /v1/interpretation-jobs/{id}/proposals로 따로 가져간다.
                    retryable이 true면 POST /v1/interpretation-jobs/{id}/retry로 다시 보낼 수 있다.
                    한 페이지는 10건이다. nextCursor를 cursor로 넘겨 다음 페이지를 받는다. 총 개수는 세지 않으므로 totalElements는 비어 있다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "우리가 만든 형식이 아닌 커서")
    CursorPage<InterpretationHistoryResponse> history(Jwt accessToken, String cursor);

    @Operation(
            summary = "실패한 요청 다시 보내기",
            description =
                    """
                    실패한 요청을 같은 입력으로 다시 보낸다. 새 잡이 만들어지므로 기록에는 실패한 요청과 다시 시도한 요청이 각각 남는다.
                    FAILED이고 사용자가 직접 넣은 요청만 다시 보낼 수 있다. NO_SCHEDULE은 다시 돌려도 같은 답이라 대상이 아니고, 메신저에서 받은 메시지는 원본 메시지마다 잡이 하나라는 제약이 있어 대상이 아니다.
                    새 요청은 원본의 말(messages)을 그대로 옮겨 담고, additionalText가 있으면 그것을 다시 보낸 때에 보낸 말 하나로 뒤에 붙인다. 기록에서는 그 한 줄이 hint로 보인다.
                    """)
    @ApiResponse(responseCode = "200", description = "다시 접수됨")
    @ApiResponse(responseCode = "404", description = "없는 잡이거나 다른 사용자의 잡")
    @ApiResponse(
            responseCode = "409",
            description =
                    "아직 끝나지 않은 요청. [남은 일정 찾기]로 만든 요청은 다시 보내도 같은 앞 요청을 잇는다 — 그 앞 요청을 이은 것이 살아 있으면(이 요청이 실패가 아니거나 실패 뒤 다시 이었으면) ALREADY_CONTINUED")
    InterpretationJobResponse retry(Jwt accessToken, UUID id, RetryInterpretationRequest request);

    @Operation(
            summary = "요청이 낳은 제안 조회",
            description =
                    """
                    기록에서 요청 하나를 열었을 때 그 요청이 만든 제안 전부를 돌려준다. 한 입력에서 여러 건이 나왔으면 전부 들어 있다.
                    아직 결과가 없거나 일정을 찾지 못한 요청은 빈 배열이다 — 없는 것이지 오류가 아니다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "없는 잡이거나 다른 사용자의 잡")
    List<ScheduleProposalResponse> proposals(Jwt accessToken, UUID id);
}
