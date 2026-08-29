package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.InterpretationController.Request;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Interpretation", description = "텍스트·이미지에서 일정 초안을 추출하는 AI 해석")
public interface InterpretationApiSpec {

    @Operation(
            summary = "일정 해석",
            description =
                    "텍스트와 이미지 URL 목록에서 일정 초안을 AI로 추출해 제안으로 저장한다. 텍스트와 이미지는 각각 선택이지만 적어도 하나는 있어야 한다. 자동화 설정이 자동 확정을 허용하고 신뢰도가 최소 신뢰도 이상이면 status가 ACCEPTED로, 아니면 PENDING으로 돌아온다.")
    @ApiResponse(responseCode = "200", description = "해석 성공")
    @ApiResponse(responseCode = "400", description = "텍스트와 이미지가 모두 비어 있음")
    @ApiResponse(responseCode = "422", description = "입력에서 일정을 찾지 못함. 제목과 시작 시각이 없으면 제안으로 남기지 않는다")
    ScheduleProposalResponse interpret(Jwt accessToken, Request request);
}
