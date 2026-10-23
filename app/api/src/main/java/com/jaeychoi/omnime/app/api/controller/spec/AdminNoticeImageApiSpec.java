package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminNoticeImageController.NoticeImageResponse;
import com.jaeychoi.omnime.app.api.controller.AdminNoticeImageController.NoticeImageUploadRequest;
import com.jaeychoi.omnime.app.api.controller.AdminNoticeImageController.NoticeImageUploadResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminNoticeImageApiSpec {

    @Operation(
            summary = "공지 사진 올릴 자리 받기",
            description =
                    """
                    공개 버킷에 사진 한 장을 올릴 주소(10분)를 준다. 받은 `uploadUrl`에 PUT한다 — 헤더 `Content-Type`은
                    요청한 형식, 본문은 정확히 `sizeBytes` 바이트. 다 올리면 `/{id}/complete`를 부른다.
                    형식은 JPEG·PNG·WebP만 받는다(HEIC는 관리자 페이지가 바꿔서 보낸다). 10MB까지.
                    올린 사진은 공지 본문에 넣고 저장해야 공지에 묶인다. 하루가 지나도록 묶이지 않으면 지워진다.
                    OPERATOR 이상.
                    """)
    @ApiResponse(responseCode = "201", description = "올릴 자리를 줌")
    @ApiResponse(
            responseCode = "400",
            description = "형식(code NOTICE_IMAGE_UNSUPPORTED_TYPE)·크기(code NOTICE_IMAGE_TOO_LARGE)·가로세로가 잘못됨")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    ResponseEntity<NoticeImageUploadResponse> requestUpload(Jwt admin, NoticeImageUploadRequest request);

    @Operation(
            summary = "공지 사진 다 올림",
            description =
                    """
                    다 올렸다고 알린다. 응답의 `url`을 본문에 `![설명](url)`로 넣는다. 만료가 없는 공개 주소다.
                    두 번 불러도 같은 답이다. OPERATOR 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "다 올림으로 표시")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    @ApiResponse(responseCode = "404", description = "그런 사진이 없다(정리됐거나 자리를 받지 않음)")
    NoticeImageResponse complete(Jwt admin, UUID id);
}
