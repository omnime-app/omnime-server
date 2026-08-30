package com.jaeychoi.omnime.app.api.controller;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.InterpretationJobApiSpec;
import com.jaeychoi.omnime.domain.interpretation.job.GetInterpretationJob;

import lombok.RequiredArgsConstructor;

/**
 * 접수한 해석이 어떻게 됐는지 되묻는 자리. SSE({@code GET /v1/events})가 있어도 이 경로는 남는다 —
 * pub/sub은 구독하고 있는 동안만 전달하므로 끊겨 있던 사이의 결과는 여기서만 확인된다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/interpretation-jobs")
public class InterpretationJobController implements InterpretationJobApiSpec {

    private final GetInterpretationJob getInterpretationJob;

    @Override
    @GetMapping("/{id}")
    public InterpretationJobResponse get(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return InterpretationJobResponse.from(getInterpretationJob.get(userIdOf(accessToken), id));
    }

    /** {@code MeController.userIdOf}와 같은 방식이다. */
    private static UUID userIdOf(Jwt accessToken) {
        try {
            return UUID.fromString(accessToken.getSubject());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Access token subject is not a user id", e);
        }
    }
}
