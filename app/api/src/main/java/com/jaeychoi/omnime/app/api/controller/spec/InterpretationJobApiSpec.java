package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.InterpretationHistoryResponse;
import com.jaeychoi.omnime.app.api.controller.InterpretationJobResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Interpretation", description = "텍스트·이미지에서 일정 초안을 추출하는 AI 해석")
public interface InterpretationJobApiSpec {

    @Operation(
            summary = "해석 잡 조회",
            description =
                    """
                    접수한 해석의 상태를 확인한다. status는 PENDING · RUNNING · DONE · NO_SCHEDULE · FAILED다.
                    DONE이면 interpretationId가 채워지고 그 값으로 AI 제안을 읽는다. NO_SCHEDULE은 실패가 아니라 입력에 일정이 없었다는 뜻이라 결과가 없고 다시 시도해도 같다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "없는 잡이거나 다른 사용자의 잡")
    InterpretationJobResponse get(Jwt accessToken, UUID id);

    @Operation(
            summary = "AI 요청 기록 조회",
            description =
                    """
                    AI에 보낸 요청과 그 결과를 최신순으로 돌려준다. 요청 하나가 한 줄이고 그것이 낳은 제안이 함께 실린다.
                    사용자가 직접 넣은 요청(inputSource가 text · image)은 결과와 무관하게 전부 나온다 — 일정을 찾지 못한 요청도 사용자가 보낸 것이라 기록에 남는다.
                    연동 메신저에서 자동으로 읽은 요청은 일정을 찾은 것(DONE)만 나온다. 사용자가 보낸 적 없는 잡담은 기록에 오르지 않는다.
                    inputSource는 열린 키다. 직접 입력이면 모달리티 이름이고 연동에서 왔으면 제공자 키라, 앱이 모르는 값이 올 수 있다.
                    최신 100건까지다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    List<InterpretationHistoryResponse> history(Jwt accessToken);
}
