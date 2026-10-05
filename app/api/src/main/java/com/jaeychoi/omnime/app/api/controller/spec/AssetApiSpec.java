package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AssetController.CompleteUploadResponse;
import com.jaeychoi.omnime.app.api.controller.AssetController.ReadUrlResponse;
import com.jaeychoi.omnime.app.api.controller.AssetController.UploadUrlRequest;
import com.jaeychoi.omnime.app.api.controller.AssetController.UploadUrlResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Asset", description = "이미지 첨부 파일 업로드")
public interface AssetApiSpec {

    @Operation(
            summary = "업로드용 presigned URL 발급",
            description = "타입·MIME 타입·크기를 검증하고 S3에 직접 PUT할 수 있는 presigned URL을 발급한다."
                    + " IMAGE는 비공개 버킷({userId}/…)에, PROFILE_PHOTO는 공개 버킷(public/{userId}/…)에 놓인다 —"
                    + " 프로필 사진은 PROFILE_PHOTO로 올린다(PUT /v1/me/profile-photo는 그 objectKey만 받는다).")
    @ApiResponse(responseCode = "201", description = "발급 성공")
    @ApiResponse(responseCode = "400", description = "지원하지 않는 MIME 타입이거나 크기가 허용 범위를 벗어남")
    ResponseEntity<UploadUrlResponse> requestUploadUrl(Jwt accessToken, UploadUrlRequest request);

    @Operation(
            summary = "업로드 완료 처리",
            description = "클라이언트가 presigned URL로 업로드를 마친 뒤 호출한다. 자산 상태를 완료로 바꾸고 공개 URL을 돌려준다.")
    @ApiResponse(responseCode = "200", description = "완료 처리 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 자산이거나 존재하지 않음")
    CompleteUploadResponse complete(Jwt accessToken, UUID id);

    @Operation(
            summary = "읽기용 presigned URL 발급",
            description =
                    """
                    업로드한 자산을 내려받을 수 있는 서명 주소를 만료 시각과 함께 돌려준다. AI가 사진에서 만든 \
                    일정의 원본 보기가 이 주소로 그려진다.

                    같은 자산을 다시 물으면 캐시된 창 안에서는 같은 주소가 나온다. 주소가 매번 달라지면 앱의 \
                    이미지 캐시가 매번 빗나가기 때문이다.""")
    @ApiResponse(responseCode = "200", description = "발급 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 자산이거나 존재하지 않음")
    ReadUrlResponse readUrl(Jwt accessToken, UUID id);
}
