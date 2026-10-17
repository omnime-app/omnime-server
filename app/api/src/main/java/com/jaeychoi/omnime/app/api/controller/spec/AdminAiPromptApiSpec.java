package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminAiPromptController.ActivateAiPromptRequest;
import com.jaeychoi.omnime.domain.admin.prompt.AdminAiPrompt;
import com.jaeychoi.omnime.domain.admin.prompt.AdminAiPromptActivation;
import com.jaeychoi.omnime.domain.admin.prompt.AdminAiPromptText;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminAiPromptApiSpec {

    @Operation(
            summary = "AI 지시문 목록",
            description =
                    """
                    열쇠(router·room-router·room-create·room-modify·create·modify·view·analyze)마다 지금 켜진 판과 올린 판들.
                    판은 배포 때 서버가 올린다 — 새 판은 후보이고 켜기 전까지 쓰지 않는다. readable이 거짓인 판(이 서버가 답 모양을
                    읽지 못함)은 켤 수 없다 — 글이 이 서버가 채우지 않는 값을 바라는 판도 켜기에서 거절된다. activatedBy가 비어 있으면 서버가 스스로 켰다(처음 배포, 또는 켜진 판을 새 서버가 읽지 못할 때).
                    글은 싣지 않는다. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    List<AdminAiPrompt> list(Jwt admin);

    @Operation(
            summary = "AI 지시문 판의 글",
            description =
                    """
                    조각을 푼 글. 끼우는 값은 {maxSteps}처럼 이름 그대로다(모델에게 갈 때 채운다). VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    @ApiResponse(responseCode = "404", description = "그런 열쇠나 판이 없다")
    AdminAiPromptText text(Jwt admin, String key, String version);

    @Operation(
            summary = "AI 지시문 판 켜기",
            description =
                    """
                    그 판을 켠다. 이 서버는 곧바로, 다른 서버는 1분 안에 새 판으로 지시문을 만든다 — 그 뒤 모든 사용자의 해석·분석이
                    새 판의 글로 모델에게 가고 새 판 이름으로 기록된다. 이미 켜진 판이면 아무것도 쓰지 않고 changed가 거짓이다.
                    OWNER만, 감사 로그(ACTIVATE_AI_PROMPT).
                    """)
    @ApiResponse(responseCode = "200", description = "켬(또는 이미 켜져 있음)")
    @ApiResponse(responseCode = "400", description = "version이 비었다")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 OWNER가 아님")
    @ApiResponse(responseCode = "404", description = "그런 열쇠나 판이 없다")
    @ApiResponse(
            responseCode = "409",
            description = "이 서버가 쓸 수 없는 판이다 — 답 모양이 다르거나 채우지 않는 값을 바란다(PROMPT_VERSION_NOT_READABLE)")
    AdminAiPromptActivation activate(
            Jwt admin, String key, ActivateAiPromptRequest request, HttpServletRequest httpRequest);

    @Operation(
            summary = "AI 지시문 되돌리기",
            description =
                    """
                    지금 판 바로 앞에 켜져 있던 다른 판을 다시 켠다(켠 기록 한 줄이 더 쌓인다). 두 번 되돌리면 다시 돌아온다.
                    OWNER만, 감사 로그(ROLL_BACK_AI_PROMPT).
                    """)
    @ApiResponse(responseCode = "200", description = "되돌림")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 OWNER가 아님")
    @ApiResponse(responseCode = "404", description = "켠 적이 없는 열쇠다")
    @ApiResponse(
            responseCode = "409",
            description = "되돌릴 앞 판이 없거나(PROMPT_NO_EARLIER_VERSION) 앞 판을 이 서버가 쓸 수 없다(PROMPT_VERSION_NOT_READABLE)")
    AdminAiPromptActivation rollBack(Jwt admin, String key, HttpServletRequest httpRequest);
}
