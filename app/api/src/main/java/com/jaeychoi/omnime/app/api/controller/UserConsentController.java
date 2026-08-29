package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.UserConsentApiSpec;
import com.jaeychoi.omnime.domain.user.ConsentSubmission;
import com.jaeychoi.omnime.domain.user.ConsentType;
import com.jaeychoi.omnime.domain.user.GetConsents;
import com.jaeychoi.omnime.domain.user.RecordConsents;
import com.jaeychoi.omnime.domain.user.UserConsent;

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
        List<ConsentSubmission> submissions = request.consents().stream()
                .map(item -> new ConsentSubmission(item.type(), item.agreed(), item.policyVersion()))
                .toList();
        return recordConsents.record(userIdOf(accessToken), submissions).stream()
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

    public record RecordConsentsRequest(@NotEmpty List<@Valid ConsentItem> consents) {}

    public record ConsentItem(@NotNull ConsentType type, @NotNull Boolean agreed, String policyVersion) {}

    public record ConsentResponse(ConsentType type, boolean agreed, String policyVersion, Instant agreedAt) {

        static ConsentResponse from(UserConsent consent) {
            return new ConsentResponse(consent.type(), consent.agreed(), consent.policyVersion(), consent.agreedAt());
        }
    }
}
