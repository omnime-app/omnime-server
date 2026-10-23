package com.jaeychoi.omnime.app.api.controller;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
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

import com.jaeychoi.omnime.app.api.controller.spec.AdminNoticeImageApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.notice.image.CompleteNoticeImageUpload;
import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImage;
import com.jaeychoi.omnime.domain.admin.notice.image.RequestNoticeImageUpload;
import com.jaeychoi.omnime.domain.admin.notice.image.RequestedNoticeImageUpload;

import lombok.RequiredArgsConstructor;

/**
 * 공지에 넣을 사진 올리기. 공지를 쓰는 것과 같은 등급({@code OPERATOR} 이상)이다.
 *
 * <p>감사 로그를 남기지 않는다. 사진은 공지에 묶여야 사용자에게 보이고, 묶는 일은 공지 쓰기·고치기가 하며 그쪽이 기록을 남긴다. 누가
 * 올렸는지는 사진 행({@code uploaded_by})에 있다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/notice-images")
public class AdminNoticeImageController implements AdminNoticeImageApiSpec {

    private final AuthorizeAdminAccess authorize;
    private final RequestNoticeImageUpload requestUpload;
    private final CompleteNoticeImageUpload completeUpload;

    @Override
    @PostMapping
    public ResponseEntity<NoticeImageUploadResponse> requestUpload(
            @AuthenticationPrincipal Jwt admin, @Valid @RequestBody NoticeImageUploadRequest request) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);

        RequestedNoticeImageUpload requested = requestUpload.request(
                adminId, request.mimeType(), request.sizeBytes(), request.width(), request.height());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new NoticeImageUploadResponse(requested.imageId(), requested.uploadUrl(), requested.expiresAt()));
    }

    @Override
    @PostMapping("/{id}/complete")
    public NoticeImageResponse complete(@AuthenticationPrincipal Jwt admin, @PathVariable UUID id) {
        authorize.require(adminId(admin), AdminRole.OPERATOR);

        NoticeImage image = completeUpload.complete(id);
        return new NoticeImageResponse(image.id(), image.url(), image.width(), image.height());
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }

    /**
     * 크기는 관리자 페이지가 줄인 뒤의 것이다. 가로·세로는 앱이 사진을 받기 전에 빈칸을 그리는 데 쓰인다. 상한은 잘못 잰 값이 앱 화면을
     * 망가뜨리지 않게 하는 선일 뿐이다 — 관리자 페이지는 긴 변 1600px로 줄여 보낸다.
     */
    public record NoticeImageUploadRequest(
            @NotBlank String mimeType,
            long sizeBytes,
            @Positive @Max(20_000) int width,
            @Positive @Max(20_000) int height) {}

    /** {@code uploadUrl}에 PUT한다. 헤더 {@code Content-Type}은 요청한 형식, 본문은 정확히 {@code sizeBytes} 바이트다. */
    public record NoticeImageUploadResponse(UUID id, URI uploadUrl, Instant expiresAt) {}

    /** {@code url}을 본문에 {@code ![설명](url)}로 넣는다. 만료가 없다. */
    public record NoticeImageResponse(UUID id, String url, int width, int height) {}
}
