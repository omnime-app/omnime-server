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
                    텍스트와 이미지 객체 키에서 일정 초안을 추출하도록 해석 잡을 만들어 대기열에 싣는다. 텍스트와 이미지는 각각 선택이지만 적어도 하나는 있어야 한다.
                    응답은 즉시 돌아오고 해석은 워커가 뒤에서 처리한다. 결과는 GET /v1/interpretation-jobs/{id}로 조회한다.
                    이미지는 읽기 주소가 아니라 POST /v1/assets/upload-url이 돌려준 objectKey로 넘긴다 — 읽기 주소는 만료되므로 재시도 시점에 이미 죽어 있을 수 있다.
                    """)
    @ApiResponse(responseCode = "202", description = "해석 접수됨")
    @ApiResponse(responseCode = "400", description = "텍스트와 이미지가 모두 비어 있음")
    ResponseEntity<InterpretationJobResponse> interpret(Jwt accessToken, InterpretationRequest request);

    @Operation(
            summary = "보관함",
            description =
                    """
                    무료 한도를 다 써서 붙잡아 둔 요청. 올린 사진과 쓴 문장을 그대로 들고 있다.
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
                    """)
    @ApiResponse(responseCode = "202", description = "다시 큐에 실렸다")
    @ApiResponse(responseCode = "402", description = "이번 달 한도가 남아 있지 않다")
    @ApiResponse(responseCode = "404", description = "그런 보류 요청이 없다")
    ResponseEntity<InterpretationJobResponse> resume(Jwt accessToken, UUID id);

    @Operation(summary = "보관함 요청 버리기", description = "한도와 무관하게 언제나 지울 수 있다.")
    @ApiResponse(responseCode = "204", description = "지웠거나 이미 없다")
    ResponseEntity<Void> discard(Jwt accessToken, UUID id);
}
