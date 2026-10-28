package com.jaeychoi.omnime.app.api.controller;

import java.util.Map;
import java.util.concurrent.Executor;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.OpsInteractionApiSpec;
import com.jaeychoi.omnime.domain.support.ops.HandleOpsInteraction;
import com.jaeychoi.omnime.domain.support.ops.OpsInbound;
import com.jaeychoi.omnime.domain.support.ops.OpsInteractionGateway;
import com.jaeychoi.omnime.domain.support.ops.OpsSignatureException;

import lombok.RequiredArgsConstructor;

/**
 * 운영 채널의 버튼·창이 오는 자리. 로그인 토큰이 없는 요청이라 신원은 서명으로만 선다. 본문은 원문 바이트 그대로 서명 확인에 쓴다. 채널은
 * 몇 초 안에 응답을 받아야 하므로 바로 응답하고, 실행은 {@code opsExecutor}에서 뒤이어 한다.
 */
@RestController
@RequiredArgsConstructor
public class OpsInteractionController implements OpsInteractionApiSpec {

    private final OpsInteractionGateway gateway;
    private final HandleOpsInteraction handle;
    private final Executor opsExecutor;

    @Override
    @PostMapping(path = "/v1/ops/interactions", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> interact(
            @RequestBody(required = false) byte[] body, @RequestHeader Map<String, String> headers) {
        OpsInbound inbound;
        try {
            inbound = gateway.parse(body, headers);
        } catch (OpsSignatureException unsigned) {
            return ResponseEntity.status(401).build();
        }
        HandleOpsInteraction.Response response = handle.respond(inbound);
        if (response.completeLater() && inbound instanceof OpsInbound.Pressed pressed) {
            opsExecutor.execute(() -> handle.complete(pressed));
        }
        return ResponseEntity.ok(response.body());
    }
}
