package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AnalyticsEventApiSpec;
import com.jaeychoi.omnime.domain.analytics.AnalyticsEventDraft;
import com.jaeychoi.omnime.domain.analytics.AnalyticsProps;
import com.jaeychoi.omnime.domain.analytics.ClientContext;
import com.jaeychoi.omnime.domain.analytics.RecordAnalyticsEvents;

import lombok.RequiredArgsConstructor;

/**
 * 앱이 보내는 행동 이벤트를 받는다.
 *
 * <p><b>{@code GET /v1/events}(SSE)와 같은 경로에 산다.</b> 스프링은 경로와 메서드로 함께 라우팅하므로
 * 둘은 부딪히지 않는다. 앱이 이미 이 주소로 보내고 있어 경로를 옮기지 않는다 — 옮기면 이미 깔린
 * 빌드가 계속 405를 받는다.
 *
 * <p><b>거절하지 않는 엔드포인트다.</b> 클라이언트 버퍼는 전송이 실패하면 이유를 가리지 않고 같은
 * 배치를 다시 보내므로, 400으로 물린 배치는 영원히 다시 온다 — 계측을 위해 만든 길이 제품을 두드리는
 * 길이 된다. 쓸 수 없는 이벤트는 그 한 건만 빠지고 나머지는 받는다({@link RecordAnalyticsEvents}).
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/events")
public class AnalyticsEventController implements AnalyticsEventApiSpec {

    /**
     * 한 요청에 받을 수 있는 이벤트 수. <b>클라이언트가 스스로 쉰 건에서 끊으므로 이 한도에 닿을 일이
     * 없다.</b> 그럼에도 두는 이유는 이 자리가 로그인만 하면 누구나 두드릴 수 있는 쓰기 경로이기
     * 때문이다 — 한도가 없으면 한 요청으로 원장을 얼마든지 부풀릴 수 있다.
     */
    private static final int MAX_BATCH = 200;

    private final RecordAnalyticsEvents recordAnalyticsEvents;

    @Override
    @PostMapping
    public ResponseEntity<Void> record(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody EventBatchRequest request) {
        recordAnalyticsEvents.record(AuthenticatedUserId.of(accessToken), drafts(request));
        return ResponseEntity.accepted().build();
    }

    private static List<AnalyticsEventDraft> drafts(EventBatchRequest request) {
        return request.events().stream()
                .map(event -> new AnalyticsEventDraft(
                        event.clientEventId(),
                        event.name(),
                        event.occurredAt(),
                        event.anonymousId(),
                        event.sessionId(),
                        new AnalyticsProps(event.props()),
                        new ClientContext(
                                event.appVersion(),
                                event.osVersion(),
                                event.locale(),
                                event.timezone(),
                                event.appBuild(),
                                event.deviceClass())))
                .toList();
    }

    /**
     * <b>이름을 {@code Request}로 두지 않는다.</b> springdoc은 중첩 record를 <b>단순 이름</b>으로
     * 스키마에 올려서, 같은 이름이 둘이면 하나가 다른 하나를 덮는다 — 실제로 이 저장소의
     * {@code POST /v1/inquiries}가 해석 요청의 본문으로 잘못 적혀 있다. 생성된 스펙은 사람이 고칠 수
     * 없는 산출물이라, 어긋나면 읽는 쪽이 그것을 사실로 믿는다.
     *
     * <p>이벤트 하나하나에는 검증을 걸지 않는다. 값이 빠진 이벤트를 400으로 물리면 그 배치가 영원히
     * 다시 오므로, 쓸 수 없는 것은 도메인이 그 한 건만 조용히 빼고 나머지를 받는다.
     */
    public record EventBatchRequest(@NotNull @Size(max = MAX_BATCH) List<EventPayload> events) {}

    /**
     * {@code appBuild}(CFBundleVersion)와 {@code deviceClass}({@code phone}·{@code pad})는 나중에 더해진
     * 칸이라 그 전 빌드는 보내지 않는다. 없으면 비워 둔 채 받는다.
     */
    public record EventPayload(
            UUID clientEventId,
            String name,
            Instant occurredAt,
            String anonymousId,
            UUID sessionId,
            Map<String, Object> props,
            String appVersion,
            String osVersion,
            String locale,
            String timezone,
            String appBuild,
            String deviceClass) {}
}
