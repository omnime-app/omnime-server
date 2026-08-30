package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;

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
}
