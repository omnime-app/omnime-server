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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.domain.asset.AssetStatus;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.asset.CompleteAssetUpload;
import com.jaeychoi.omnime.domain.asset.CompletedAssetUpload;
import com.jaeychoi.omnime.domain.asset.RequestAssetUpload;
import com.jaeychoi.omnime.domain.asset.RequestedAssetUpload;

@RestController
@RequestMapping("/v1/assets")
public class AssetController {

    private final RequestAssetUpload requestAssetUpload;
    private final CompleteAssetUpload completeAssetUpload;

    public AssetController(RequestAssetUpload requestAssetUpload, CompleteAssetUpload completeAssetUpload) {
        this.requestAssetUpload = requestAssetUpload;
        this.completeAssetUpload = completeAssetUpload;
    }

    @PostMapping("/upload-url")
    public ResponseEntity<UploadUrlResponse> requestUploadUrl(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody UploadUrlRequest request) {
        RequestedAssetUpload upload = requestAssetUpload.requestUpload(
                userIdOf(accessToken), request.type(), request.mimeType(), request.sizeBytes());
        return ResponseEntity.status(HttpStatus.CREATED).body(UploadUrlResponse.from(upload));
    }

    @PostMapping("/{id}/complete")
    public CompleteUploadResponse complete(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        CompletedAssetUpload completed = completeAssetUpload.complete(userIdOf(accessToken), id);
        return CompleteUploadResponse.from(completed);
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

    public record CompleteUploadResponse(UUID assetId, AssetStatus status, URI url) {

        static CompleteUploadResponse from(CompletedAssetUpload completed) {
            return new CompleteUploadResponse(completed.assetId(), completed.status(), completed.url());
        }
    }
}
