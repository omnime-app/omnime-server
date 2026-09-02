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
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody Request request) {
        Inquiry inquiry = submitInquiry.submit(
                userIdOf(accessToken), request.category(), request.title(), request.content(), request.contactEmail());
        return ResponseEntity.status(HttpStatus.CREATED).body(new InquiryResponse(inquiry.id(), inquiry.status()));
    }

    /** {@code MeController.userIdOf}와 같은 방식으로 액세스 토큰의 {@code sub}에서 사용자 id를 읽는다. */
    private static UUID userIdOf(Jwt accessToken) {
        try {
            return UUID.fromString(accessToken.getSubject());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Access token subject is not a user id", e);
        }
    }

    public record Request(
            @NotNull InquiryCategory category,
            @NotBlank @Size(max = 200) String title,
            @NotBlank String content,
            @Email @Size(max = 320) String contactEmail) {}

    public record InquiryResponse(UUID id, InquiryStatus status) {}
}
