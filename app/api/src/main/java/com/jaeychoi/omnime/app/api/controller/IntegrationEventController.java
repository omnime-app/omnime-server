package com.jaeychoi.omnime.app.api.controller;

import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.IntegrationEventApiSpec;
import com.jaeychoi.omnime.domain.integration.message.InboundEventOutcome;
import com.jaeychoi.omnime.domain.integration.message.RawInboundEvent;
import com.jaeychoi.omnime.domain.integration.message.ReceiveIntegrationMessage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 연동한 메신저가 메시지를 보내 오는 자리. 앱이 아니라 제공자가 직접 부른다.
 *
 * <p>{@code @AuthenticationPrincipal}을 쓰지 않는다. 이 요청에는 로그인 토큰이 실릴 수 없고 신원은
 * 서명 검증으로만 선다 — {@code /callback}과 같은 이유로 {@code permitAll}이다.
 *
 * <p>본문을 {@code byte[]}로 받는다. 제공자들이 서명을 원문 바이트 위에서 계산하므로, DTO로 파싱해
 * 도메인에 넘기면 검증에 쓸 원문이 이미 사라져 있다.
 */
@RequiredArgsConstructor
@Slf4j
@RestController
@RequestMapping("/v1/integrations")
public class IntegrationEventController implements IntegrationEventApiSpec {

    private final ReceiveIntegrationMessage receiveIntegrationMessage;

    @Override
    @PostMapping(path = "/{providerKey}/events", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> receive(
            @PathVariable String providerKey,
            @RequestBody(required = false) byte[] body,
            @RequestHeader Map<String, String> headers) {
        InboundEventOutcome outcome =
                receiveIntegrationMessage.receive(new RawInboundEvent(providerKey, body, headers));

        if (outcome.handshakeChallenge().isPresent()) {
            log.info("{} events in: address verification", providerKey);
            return ResponseEntity.ok(outcome.challenge());
        }
        // 본문도 방 id도 남기지 않는다. 남기는 것은 몇 개가 들어오고 몇 개가 버려졌는지뿐이다 —
        // 그것이 없으면 "왜 메시지가 안 들어오지"에 답할 방법이 없다. discarded는 관문이 내린 결정이라
        // ignored와 나눠 센다. 섞으면 관문이 너무 세게 잡고 있는 것을 알아챌 수 없다.
        log.info(
                "{} events in: stored={} discarded={} ignored={}",
                providerKey,
                outcome.stored(),
                outcome.discarded(),
                outcome.ignored());
        return ResponseEntity.ok().build();
    }
}
