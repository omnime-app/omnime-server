package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.InquiryController.InquiryResponse;
import com.jaeychoi.omnime.app.api.controller.InquiryController.InquirySubmitRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Inquiry", description = "고객 문의 접수")
public interface InquiryApiSpec {

    @Operation(summary = "문의 접수", description = "사용자의 문의를 접수한다.")
    @ApiResponse(responseCode = "201", description = "접수 성공")
    ResponseEntity<InquiryResponse> submit(Jwt accessToken, InquirySubmitRequest request);
}
