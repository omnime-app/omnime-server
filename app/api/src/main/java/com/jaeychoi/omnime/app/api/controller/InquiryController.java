package com.jaeychoi.omnime.app.api.controller;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.InquiryApiSpec;
import com.jaeychoi.omnime.domain.inquiry.Inquiry;
import com.jaeychoi.omnime.domain.inquiry.InquiryCategory;
import com.jaeychoi.omnime.domain.inquiry.InquiryStatus;
import com.jaeychoi.omnime.domain.inquiry.SubmitInquiry;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/inquiries")
public class InquiryController implements InquiryApiSpec {

    private final SubmitInquiry submitInquiry;

    @Override
    @PostMapping
    public ResponseEntity<InquiryResponse> submit(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody InquirySubmitRequest request) {
        Inquiry inquiry = submitInquiry.submit(
                AuthenticatedUserId.of(accessToken),
                request.category(),
                request.title(),
                request.content(),
                request.contactEmail());
        return ResponseEntity.status(HttpStatus.CREATED).body(new InquiryResponse(inquiry.id(), inquiry.status()));
    }

    /**
     * <b>이름을 {@code Request}로 두지 않는다.</b> springdoc은 중첩 record를 <b>단순 이름</b>으로
     * 스키마에 올려서, 같은 이름이 둘이면 하나가 다른 하나를 덮는다. 실제로 이 저장소의 생성된
     * 스펙에서 {@code POST /v1/inquiries}가 오랫동안 해석 요청의 본문으로 적혀 있었다 — 스펙만 보고
     * 부르면 400을 받는데, 생성물이라 사람이 손으로 고칠 수도 없다.
     */
    public record InquirySubmitRequest(
            @NotNull InquiryCategory category,
            @NotBlank @Size(max = 200) String title,
            // 상한이 없던 때는 누구나 수만 자짜리 행을 계속 쌓을 수 있었다. 문의 한 건으로 넉넉한 길이다.
            @NotBlank @Size(max = 5000) String content,
            @Email @Size(max = 320) String contactEmail) {}

    public record InquiryResponse(UUID id, InquiryStatus status) {}
}
