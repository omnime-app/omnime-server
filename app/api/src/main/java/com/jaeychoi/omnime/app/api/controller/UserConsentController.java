package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.UserConsentApiSpec;
import com.jaeychoi.omnime.domain.user.consent.ConsentSubmission;
import com.jaeychoi.omnime.domain.user.consent.ConsentType;
import com.jaeychoi.omnime.domain.user.consent.GetConsents;
import com.jaeychoi.omnime.domain.user.consent.RecordConsents;
import com.jaeychoi.omnime.domain.user.consent.UserConsent;

import lombok.RequiredArgsConstructor;

/** 온보딩 약관 동의 이력. 만 14세 이상/이용약관/개인정보 수집·이용은 필수, 마케팅 수신은 선택이다. */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/me/consents")
public class UserConsentController implements UserConsentApiSpec {

    private final RecordConsents recordConsents;
    private final GetConsents getConsents;

    @Override
    @PutMapping
    public List<ConsentResponse> record(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody RecordConsentsRequest request) {
        return recordConsents.record(userIdOf(accessToken), request.toSubmissions()).stream()
                .map(ConsentResponse::from)
                .toList();
    }

    @Override
    @GetMapping
    public List<ConsentResponse> get(@AuthenticationPrincipal Jwt accessToken) {
        return getConsents.latestFor(userIdOf(accessToken)).stream()
                .map(ConsentResponse::from)
                .toList();
    }

    /**
     * 액세스 토큰의 {@code sub}은 우리가 넣은 사용자 UUID다. {@code MeController}와 같은 방식으로 읽는다.
     */
    private static UUID userIdOf(Jwt accessToken) {
        try {
            return UUID.fromString(accessToken.getSubject());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Access token subject is not a user id", e);
        }
    }

    /** 온보딩 화면의 체크박스 네 개를 그대로 받는다. 동의한 약관 버전은 서버가 정한다. */
    public record RecordConsentsRequest(
            @NotNull Boolean agreedToAge,
            @NotNull Boolean agreedToTerms,
            @NotNull Boolean agreedToPrivacy,
            @NotNull Boolean agreedToMarketing) {

        List<ConsentSubmission> toSubmissions() {
            return List.of(
                    new ConsentSubmission(ConsentType.AGE_14_OVER, agreedToAge),
                    new ConsentSubmission(ConsentType.TERMS_OF_SERVICE, agreedToTerms),
                    new ConsentSubmission(ConsentType.PRIVACY_POLICY, agreedToPrivacy),
                    new ConsentSubmission(ConsentType.MARKETING, agreedToMarketing));
        }
    }

    public record ConsentResponse(ConsentType type, boolean agreed, String policyVersion, Instant agreedAt) {

        static ConsentResponse from(UserConsent consent) {
            return new ConsentResponse(consent.type(), consent.agreed(), consent.policyVersion(), consent.agreedAt());
        }
    }
}
