package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.InterpretationController.Request;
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
                    텍스트와 이미지 객체 키에서 일정 초안을 추출하도록 해석 잡을 만들어 대기열에 싣는다. 텍스트와 이미지는 각각 선택이지만 적어도 하나는 있어야 한다.
                    응답은 즉시 돌아오고 해석은 워커가 뒤에서 처리한다. 결과는 GET /v1/interpretation-jobs/{id}로 조회한다.
                    이미지는 읽기 주소가 아니라 POST /v1/assets/upload-url이 돌려준 objectKey로 넘긴다 — 읽기 주소는 만료되므로 재시도 시점에 이미 죽어 있을 수 있다.
                    """)
    @ApiResponse(responseCode = "202", description = "해석 접수됨")
    @ApiResponse(responseCode = "400", description = "텍스트와 이미지가 모두 비어 있음")
    ResponseEntity<InterpretationJobResponse> interpret(Jwt accessToken, Request request);
}
