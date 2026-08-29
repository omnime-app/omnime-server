package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AssetController.CompleteUploadResponse;
import com.jaeychoi.omnime.app.api.controller.AssetController.UploadUrlRequest;
import com.jaeychoi.omnime.app.api.controller.AssetController.UploadUrlResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Asset", description = "이미지·오디오 첨부 파일 업로드")
public interface AssetApiSpec {

    @Operation(
            summary = "업로드용 presigned URL 발급",
            description = "타입·MIME 타입·크기를 검증하고 S3에 직접 PUT할 수 있는 presigned URL을 발급한다.")
    @ApiResponse(responseCode = "201", description = "발급 성공")
    @ApiResponse(responseCode = "400", description = "지원하지 않는 MIME 타입이거나 크기가 허용 범위를 벗어남")
    ResponseEntity<UploadUrlResponse> requestUploadUrl(Jwt accessToken, UploadUrlRequest request);

    @Operation(
            summary = "업로드 완료 처리",
            description = "클라이언트가 presigned URL로 업로드를 마친 뒤 호출한다. 자산 상태를 완료로 바꾸고 공개 URL을 돌려준다.")
    @ApiResponse(responseCode = "200", description = "완료 처리 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 자산이거나 존재하지 않음")
    CompleteUploadResponse complete(Jwt accessToken, UUID id);
}
