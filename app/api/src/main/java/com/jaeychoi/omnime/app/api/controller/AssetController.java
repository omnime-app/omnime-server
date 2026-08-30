package com.jaeychoi.omnime.app.api.controller;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AssetApiSpec;
import com.jaeychoi.omnime.domain.asset.AssetReadUrl;
import com.jaeychoi.omnime.domain.asset.AssetStatus;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.asset.CompleteAssetUpload;
import com.jaeychoi.omnime.domain.asset.CompletedAssetUpload;
import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.asset.RequestAssetUpload;
import com.jaeychoi.omnime.domain.asset.RequestedAssetUpload;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/assets")
public class AssetController implements AssetApiSpec {

    private final RequestAssetUpload requestAssetUpload;
    private final CompleteAssetUpload completeAssetUpload;
    private final GetAssetReadUrl getAssetReadUrl;

    @Override
    @PostMapping("/upload-url")
    public ResponseEntity<UploadUrlResponse> requestUploadUrl(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody UploadUrlRequest request) {
        RequestedAssetUpload upload = requestAssetUpload.requestUpload(
                userIdOf(accessToken), request.type(), request.mimeType(), request.sizeBytes());
        return ResponseEntity.status(HttpStatus.CREATED).body(UploadUrlResponse.from(upload));
    }

    @Override
    @PostMapping("/{id}/complete")
    public CompleteUploadResponse complete(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        CompletedAssetUpload completed = completeAssetUpload.complete(userIdOf(accessToken), id);
        return CompleteUploadResponse.from(completed);
    }

    /**
     * 업로드한 사진을 다시 볼 수 있는 주소를 내준다.
     *
     * <p><b>사용자는 토큰에서만 온다.</b> presigned URL은 쥔 사람이 인증 없이 객체를 가져갈 수 있는
     * 자격 증명이라, 누구의 자산인지를 파라미터로 받으면 남의 사진 주소를 발급받을 수 있다. 남의
     * 것이면 403이 아니라 404다 — 존재 여부까지 감춘다.
     */
    @Override
    @GetMapping("/{id}/read-url")
    public ReadUrlResponse readUrl(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return ReadUrlResponse.from(getAssetReadUrl.byIdForUser(userIdOf(accessToken), id));
    }

    /**
     * 액세스 토큰의 {@code sub}은 우리가 넣은 사용자 UUID다. {@code MeController.userIdOf}와 같은
     * 방식이다.
     */
    private static UUID userIdOf(Jwt accessToken) {
        try {
            return UUID.fromString(accessToken.getSubject());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Access token subject is not a user id", e);
        }
    }

    public record UploadUrlRequest(@NotNull AssetType type, @NotBlank String mimeType, @Positive long sizeBytes) {}

    public record UploadUrlResponse(UUID assetId, URI uploadUrl, String objectKey, Instant expiresAt) {

        static UploadUrlResponse from(RequestedAssetUpload upload) {
            return new UploadUrlResponse(upload.assetId(), upload.uploadUrl(), upload.objectKey(), upload.expiresAt());
        }
    }

    /**
     * {@code expiresAt}은 이 주소가 죽는 시각이다. 앱은 그때까지만 이 주소를 캐시할 수 있다 — 같은
     * 자산을 다시 물으면 서버가 캐시된 창 안에서는 같은 주소를 돌려주므로, 앱의 이미지 캐시도 함께
     * 맞아떨어진다.
     */
    public record ReadUrlResponse(UUID assetId, URI url, Instant expiresAt) {

        static ReadUrlResponse from(AssetReadUrl readUrl) {
            return new ReadUrlResponse(readUrl.assetId(), readUrl.url(), readUrl.expiresAt());
        }
    }

    public record CompleteUploadResponse(UUID assetId, AssetStatus status, URI url) {

        static CompleteUploadResponse from(CompletedAssetUpload completed) {
            return new CompleteUploadResponse(completed.assetId(), completed.status(), completed.url());
        }
    }
}
