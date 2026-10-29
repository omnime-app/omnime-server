package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.jaeychoi.omnime.app.api.controller.spec.AiActionApiSpec;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;

import lombok.RequiredArgsConstructor;

/** AI가 확인을 기다리며 남긴 일(확인 카드) — 보기, 확인, 거절. 확인하면 그때 누른 사람의 권한으로 다시 검사하고 실행한다. */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/ai-actions")
public class AiActionController implements AiActionApiSpec {

    private final PendingActions pendingActions;

    @Override
    @GetMapping
    public List<AiActionResponse> pending(@AuthenticationPrincipal Jwt accessToken) {
        return pendingActions.pending(AuthenticatedUserId.of(accessToken)).stream()
                .map(action -> AiActionResponse.from(action, pendingActions.expiresAt(action)))
                .toList();
    }

    @Override
    @PostMapping("/{id}/confirm")
    public AiActionResponse confirm(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @RequestBody(required = false) JsonNode input) {
        PendingAction done = pendingActions.confirm(
                AuthenticatedUserId.of(accessToken),
                id,
                input == null || !input.isObject() ? JsonNodeFactory.instance.objectNode() : input);
        return AiActionResponse.from(done, pendingActions.expiresAt(done));
    }

    @Override
    @PostMapping("/{id}/decline")
    public ResponseEntity<Void> decline(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        pendingActions.decline(AuthenticatedUserId.of(accessToken), id);
        return ResponseEntity.noContent().build();
    }

    /**
     * 확인 카드 하나.
     *
     * @param kind 무슨 일인지({@code create_team}·{@code edit_team}·{@code team_invite}·{@code join_request}·
     *     {@code remove_member}·{@code delete_team}·{@code time_poll}·{@code settings} 등). {@code settings}(설정 바꾸기)는
     *     {@code details.device}의 기기 설정을 앱이 그 폰에서 먼저 바꾼 뒤 확인을 보낸다 — 서버는 계정 몫만 바꾼다
     * @param summary 카드에 보일 한 줄. 서버가 짓는다
     * @param details 카드가 보여 줄 값(모임 이름·색, 내보낼 사람 이름 등). 종류마다 다르다
     * @param status {@code PENDING}·{@code RUNNING}·{@code DONE}·{@code DECLINED}
     * @param expiresAt 이때가 지나면 확인할 수 없다. 기다리는 카드는 이때 접는다
     * @param result 실행한 뒤 돌려준 것(새 모임 id, 초대 주소 등). 실행 전이면 비어 있다
     * @param closedReason 사람이 거절하지 않았는데 서버가 닫은 까닭({@code SUPERSEDED} 같은 대상의 새 카드가 나옴 ·
     *     {@code SIBLING_DONE} 같은 대상의 다른 카드를 실행함 · {@code CANNOT_SUCCEED} 다시 눌러도 안 될 까닭으로 막힘 · {@code DISMISSED} 대화에서 "그거 하지 마"로 닫음). 그때 상태는
     *     {@code DECLINED}다(옛 앱은 접힌 카드로 그린다). 서버가 닫지 않았으면 없다
     * @param closedMessage {@code CANNOT_SUCCEED}의 한 줄("끝난 모임이에요."). 그 밖에는 없다
     */
    public record AiActionResponse(
            UUID id,
            UUID requestId,
            String kind,
            String summary,
            JsonNode details,
            PendingAction.Status status,
            Instant createdAt,
            Instant expiresAt,
            JsonNode result,
            PendingAction.Closure.Reason closedReason,
            String closedMessage) {

        static AiActionResponse from(PendingAction action, Instant expiresAt) {
            return new AiActionResponse(
                    action.id(),
                    action.requestId().orElse(null),
                    action.kind(),
                    action.summary(),
                    action.payload().path("shown"),
                    action.status(),
                    action.createdAt(),
                    expiresAt,
                    action.result().orElse(null),
                    action.closure().map(PendingAction.Closure::reason).orElse(null),
                    action.closure().flatMap(PendingAction.Closure::message).orElse(null));
        }
    }
}
