package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.http.ResponseEntity;

import com.jaeychoi.omnime.app.api.controller.InterpretationController.Request;
import com.jaeychoi.omnime.domain.interpretation.ScheduleDraft;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Interpretation", description = "텍스트·이미지에서 일정 초안을 추출하는 AI 해석")
public interface InterpretationApiSpec {

    @Operation(summary = "일정 해석", description = "텍스트와 이미지 URL 목록에서 일정 초안(제목·시간·장소·신뢰도)을 AI로 추출한다. 확정 저장은 별도 API가 담당한다.")
    @ApiResponse(responseCode = "200", description = "해석 성공")
    ResponseEntity<ScheduleDraft> interpret(Request request);
}
