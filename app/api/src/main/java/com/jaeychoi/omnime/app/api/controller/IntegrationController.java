package com.jaeychoi.omnime.app.api.controller;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import com.jaeychoi.omnime.app.api.controller.spec.IntegrationApiSpec;
import com.jaeychoi.omnime.domain.integration.authorization.CompleteIntegrationAuthorization;
import com.jaeychoi.omnime.domain.integration.authorization.StartedAuthorization;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationOverview;
import com.jaeychoi.omnime.domain.integration.connection.ListTeamIntegrations;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.ListIntegrationProviders;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeamStatus;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.team.TeamEndedException;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@RequiredArgsConstructor
@Slf4j
@RestController
@RequestMapping("/v1/integrations")
public class IntegrationController implements IntegrationApiSpec {

    private static final String ACCESS_DENIED = "access_denied";

    @Value("${integration.app-return-uri}")
    private String appReturnUri;

    private final ListIntegrationProviders listIntegrationProviders;
    private final CompleteIntegrationAuthorization completeIntegrationAuthorization;
    private final ListTeamIntegrations listTeamIntegrations;
    private final ScheduleMembers members;

    /**
     * <b>{@code kind}가 없으면 메신저만 돌려준다.</b> 이 엔드포인트는 캘린더가 카탈로그에 들어오기 전에
     * 이미 배포된 앱이 파라미터 없이 부르고 있고, 그 앱은 받은 목록을 그대로 "연동하기" 화면에 그린다.
     * 전부 돌려주면 이미 나가 있는 앱의 메신저 목록에 캘린더 행이 끼어들어, 누르는 순간 있지도 않은
     * OAuth 흐름으로 들어간다. 기본값을 두지 않고 필수로 만드는 것도 같은 이유로 안 된다 — 지금
     * 동작하는 앱이 400을 받는다.
     *
     * <p>새 종류를 더할 때마다 이 기본값을 다시 생각하지 않아도 된다. 명시하지 않은 호출자는 언제나
     * 자기가 알던 세계(메신저)를 본다.
     */
    @Override
    @GetMapping("/providers")
    public List<IntegrationProviderResponse> providers(@RequestParam(required = false) IntegrationProviderKind kind) {
        return listIntegrationProviders.list(kind == null ? IntegrationProviderKind.MESSENGER : kind).stream()
                .map(IntegrationProviderResponse::from)
                .toList();
    }

    /**
     * 설정 › 연동 — <b>내가 연동한 것</b>만, 내가 모임장인 모임(진행 중·삭제 대기)별로. 연동이 없는 모임도 칸이 온다. 멤버로만 있는
     * 모임의 연동은 오지 않는다 — 그 모임 화면({@code GET /v1/teams/{teamId}/integrations})에서 본다.
     */
    @Override
    @GetMapping
    public IntegrationOverviewResponse overview(@AuthenticationPrincipal Jwt accessToken) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        IntegrationOverview overview = listTeamIntegrations.overview(userId);
        Map<UUID, String> names = members.nicknamesOf(List.of(userId));
        return new IntegrationOverviewResponse(
                new UsageResponse(overview.used(), overview.limit(), overview.roomsPerIntegration()),
                overview.teams().stream()
                        .map(team -> new OwnedTeamResponse(
                                team.team().id(),
                                team.team().name(),
                                team.team().color(),
                                team.team().status(),
                                team.connections().stream()
                                        .map(integration ->
                                                TeamIntegrationResponse.of(team.team(), integration, userId, names))
                                        .toList()))
                        .toList());
    }

    /**
     * 제공자가 브라우저를 여기로 되돌린다. 로그인 토큰이 없는 요청이므로 주인은 {@code state}로 되찾는다.
     *
     * <p>연동을 마치면 앱 스킴으로 다시 302를 보낸다. 브라우저 세션은 그 주소를 보고 닫히고 앱이 결과를
     * 읽는다. 실패해도 같은 자리로 보낸다 — 사용자를 브라우저 안에 남겨두면 빠져나올 방법이 없다.
     */
    @Override
    @GetMapping("/{providerKey}/callback")
    public ResponseEntity<Void> completeAuthorization(
            @PathVariable String providerKey,
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error) {
        log.info(
                "{} callback in: code={} state={} error={}",
                providerKey,
                code == null ? "none" : "present",
                state == null ? "none" : "present",
                error == null ? "none" : error);

        CallbackOutcome outcome = complete(providerKey, code, state, error);
        UriComponentsBuilder location =
                UriComponentsBuilder.fromUriString(appReturnUri).queryParam("status", outcome.status());
        if (outcome.connectionId() != null) {
            location.queryParam("connectionId", outcome.connectionId());
        }
        if (outcome.teamId() != null) {
            location.queryParam("teamId", outcome.teamId());
        }
        if (outcome.reason() != null) {
            location.queryParam("reason", outcome.reason());
        }
        URI target = location.build(true).toUri();
        log.info("{} callback out: 302 -> {}", providerKey, target);
        return ResponseEntity.status(HttpStatus.FOUND).location(target).build();
    }

    /**
     * 사용자가 거절한 것과 요청이 잘못된 것은 다르다. 둘을 모두 {@code denied}로 보내면 앱은 취소로
     * 읽고 아무 말도 하지 않는다 — 사용자는 왜 연동이 안 됐는지 알 수 없다. 제공자가 준 오류 코드는
     * 그대로 실어 보낸다. OAuth 오류 코드는 민감한 값이 아니고, 이게 없으면 원인을 좁힐 수 없다.
     */
    private CallbackOutcome complete(String providerKey, String code, String state, String error) {
        if (error != null && !error.isBlank()) {
            log.warn("{} authorization callback carried error={}", providerKey, error);
            return ACCESS_DENIED.equals(error) ? CallbackOutcome.denied() : CallbackOutcome.failed(error);
        }
        if (code == null || code.isBlank() || state == null || state.isBlank()) {
            return CallbackOutcome.failed("missing_code");
        }
        try {
            IntegrationConnection connection = completeIntegrationAuthorization.complete(providerKey, code, state);
            return CallbackOutcome.connected(connection.id(), connection.teamId());
        } catch (PlanLimitExceededException e) {
            // 연동 수 상한은 사용자가 할 일이 다르다 — 다시 시도해도 같고 하나를 빼야 한다. 이유를 싣지
            // 않으면 앱은 "연동하지 못했어요"만 말할 수 있다. 다른 상한은 이 자리에 올 일이 없어 이유를
            // 싣지 않는다.
            log.warn("{} authorization callback hit plan limit {}", providerKey, e.limit());
            return CallbackOutcome.failed(
                    e.limit() == PlanLimit.INTEGRATION_LIMIT ? e.limit().name() : null);
        } catch (TeamOwnerOnlyException | TeamNotFoundException e) {
            // 로그인하는 사이 모임장을 넘겼거나 모임에서 빠졌다. 앱은 "모임장만 연동할 수 있어요"를 띄운다.
            log.warn("{} authorization callback hit a team that is no longer owned", providerKey);
            return CallbackOutcome.failed("TEAM_OWNER_ONLY");
        } catch (TeamEndedException e) {
            log.warn("{} authorization callback hit an ended team", providerKey);
            return CallbackOutcome.failed("TEAM_ENDED");
        } catch (RuntimeException e) {
            log.warn("{} authorization callback failed: {}", providerKey, e.toString());
            return CallbackOutcome.failed(null);
        }
    }

    /**
     * 성공에는 <b>방금 만들어진 연동의 id</b>를 함께 싣는다. 한 제공자에 계정을 여러 개 붙일 수 있으므로
     * 앱이 "그 제공자의 첫 번째 연결"을 골라서는 안 된다 — 회사 계정을 붙였는데 개인 계정으로 이동한다.
     *
     * <p>정적 팩터리로만 만든다. {@code connected}가 id를 인자로 요구하므로 id 없는 성공은 만들 수 없고,
     * 실패에는 붙일 id가 애초에 없다.
     */
    private record CallbackOutcome(String status, String reason, UUID connectionId, UUID teamId) {

        static CallbackOutcome connected(UUID connectionId, UUID teamId) {
            return new CallbackOutcome("connected", null, connectionId, teamId);
        }

        static CallbackOutcome denied() {
            return new CallbackOutcome("denied", null, null, null);
        }

        static CallbackOutcome failed(String reason) {
            return new CallbackOutcome("failed", reason, null, null);
        }
    }

    /**
     * {@code logoUrl}은 아직 채워지지 않았을 수 있다. 클라이언트는 비어 있으면 자리표시자를 그린다.
     *
     * 앱은 이 값으로 "연동하기"와 "계정 추가"를 다르게 그린다 — 하드코딩하면 제공자가 늘 때마다 앱을
     * 다시 내야 한다.
     *
     * {@code consentNotice}와 {@code requirementNotice}는 앱에서 그려지는 자리가 다르다. 앞은 제공자를
     * 누른 뒤 뜨는 알럿이고, 뒤는 누르기 전 목록 행에 붙는 한 줄이다. 둘 다 비어 있을 수 있다.
     */
    public record IntegrationProviderResponse(
            String key,
            IntegrationProviderKind kind,
            String displayName,
            String logoUrl,
            boolean available,
            String consentNotice,
            String requirementNotice,
            int sortOrder) {

        static IntegrationProviderResponse from(IntegrationProvider provider) {
            return new IntegrationProviderResponse(
                    provider.key(),
                    provider.kind(),
                    provider.displayName(),
                    provider.logoUrl() == null ? null : provider.logoUrl().toString(),
                    provider.available(),
                    provider.consentNotice(),
                    provider.requirementNotice(),
                    provider.sortOrder());
        }
    }

    public record AuthorizationResponse(String authorizeUrl, String state) {

        static AuthorizationResponse from(StartedAuthorization started) {
            return new AuthorizationResponse(started.authorizeUrl().toString(), started.state());
        }
    }

    /**
     * 설정 › 연동 한 화면.
     *
     * @param usage 내가 모임장인 모임들에 붙인 연동의 합계("연동 2개 중 N개 사용")와 연동 하나가 고를 수 있는 방 수
     * @param teams 내가 모임장인 진행 중·삭제 대기 모임, 들어온 차례. 연동이 없어도 칸이 온다
     */
    public record IntegrationOverviewResponse(UsageResponse usage, List<OwnedTeamResponse> teams) {}

    public record UsageResponse(int used, int limit, int roomsPerIntegration) {}

    /** @param status 삭제 대기({@code PENDING_DELETE})면 그 모임의 연동은 대화를 읽지 않는다 */
    public record OwnedTeamResponse(
            UUID teamId,
            String name,
            String color,
            IntegrationTeamStatus status,
            List<TeamIntegrationResponse> connections) {}
}
