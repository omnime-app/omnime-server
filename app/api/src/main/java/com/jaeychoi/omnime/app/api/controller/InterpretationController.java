package com.jaeychoi.omnime.app.api.controller;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.InterpretationApiSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleInterpretationService;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/schedule-interpretations")
public class InterpretationController implements InterpretationApiSpec {

    private final ScheduleInterpretationService service;

    @Override
    @PostMapping
    public ScheduleProposalResponse interpret(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody Request request) {
        return ScheduleProposalResponse.from(
                service.interpret(userIdOf(accessToken), request.text(), request.imageUrls()));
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

    /**
     * {@code text}와 {@code imageUrls}는 각각 선택이지만 적어도 하나는 있어야 한다. 스크린샷만 올리는
     * 흐름이 있어서 텍스트를 필수로 두지 않는다. 둘 다 비면 도메인이 거부한다.
     */
    public record Request(String text, List<URI> imageUrls) {}
}
