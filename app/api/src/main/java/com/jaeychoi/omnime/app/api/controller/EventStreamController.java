package com.jaeychoi.omnime.app.api.controller;

import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.jaeychoi.omnime.app.api.controller.spec.EventStreamApiSpec;

import lombok.RequiredArgsConstructor;

/**
 * 로그인한 사용자에게 일어난 일을 밀어 주는 스트림 하나.
 *
 * <p><b>앱은 아직 이 엔드포인트를 쓰지 않는다. 붙는 클라이언트가 없는 것은 의도다.</b> 앱은 지금
 * {@code GET /v1/interpretation-jobs/{id}} 폴링으로 결과를 얻는다. 이 자리를 지금 만들어 두는 이유는
 * 워커를 별도 프로세스로 떼어낼 때 결과를 앱까지 전달하는 경로가 그때 처음 설계되지 않게 하려는
 * 것이다 — 워커 → Redis PUBLISH → API SUBSCRIBE → SseEmitter는 프로세스가 갈라져도 그대로다.
 * 쓰이지 않는다고 지우면 그 경로를 다시 만들어야 한다.
 *
 * <p>스트림은 잡별이 아니라 사용자 단위다. 잡별로 열면 메신저에서 온 해석은 앱이 잡 id를 모르므로
 * 받지 못한다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/events")
public class EventStreamController implements EventStreamApiSpec {

    private final UserEventStreams streams;

    @Override
    @GetMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@AuthenticationPrincipal Jwt accessToken) {
        return streams.open(userIdOf(accessToken));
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
