package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminMarketingPushApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.marketing.GetMarketingAudience;
import com.jaeychoi.omnime.domain.admin.marketing.ListMarketingCampaigns;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingAudience;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingAudienceFilter;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingCampaign;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingCampaignStatus;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingCampaignSummary;
import com.jaeychoi.omnime.domain.admin.marketing.QuietHours;
import com.jaeychoi.omnime.domain.admin.marketing.RequestMarketingPush;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 운영 › 푸시 보내기. 광고성 푸시를 수신 동의한 사람에게만 보낸다.
 *
 * <p><b>등급이 갈린다.</b> 받는 사람 수와 보낸 기록은 {@code VIEWER} 이상, 보내기는 {@code OPERATOR} 이상이다(2026-10-02
 * 결정 Q3). 지표를 보라고 만든 계정이 사용자 전체에게 광고를 보낼 수 있으면 안 된다. 토큰의 등급을 믿지 않고 계정을
 * 다시 읽는다 — 이유는 {@link AuthorizeAdminAccess}에 있다.
 *
 * <p>대상은 서버가 정한다. 사람을 고르거나 목록을 보여 주는 경로를 두지 않고 수만 준다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/marketing-pushes")
public class AdminMarketingPushController implements AdminMarketingPushApiSpec {

    private static final DateTimeFormatter HOUR_MINUTE = DateTimeFormatter.ofPattern("HH:mm");

    private final GetMarketingAudience getMarketingAudience;
    private final RequestMarketingPush requestMarketingPush;
    private final ListMarketingCampaigns listMarketingCampaigns;

    @Override
    @GetMapping("/audience")
    public MarketingAudienceResponse audience(
            @RequestParam(required = false) String appVersionMin,
            @RequestParam(required = false) String appVersionMax,
            @RequestParam(required = false) Integer activeWithinDays,
            @RequestParam(required = false) Integer inactiveForDays) {
        return MarketingAudienceResponse.from(getMarketingAudience.get(
                new MarketingAudienceFilter(appVersionMin, appVersionMax, activeWithinDays, inactiveForDays)));
    }

    /** 접수만 하고 곧바로 202로 돌아온다. 실제 발송은 워커가 뒤에서 나눠 한다. */
    @Override
    @RequiresAdminRole(AdminRole.OPERATOR)
    @PostMapping
    public ResponseEntity<MarketingPushAcceptedResponse> send(
            @AuthenticationPrincipal Jwt admin,
            @Valid @RequestBody MarketingPushSendRequest request,
            HttpServletRequest httpRequest) {
        UUID adminId = adminId(admin);

        MarketingCampaign campaign = requestMarketingPush.request(
                adminId,
                request.title(),
                request.body(),
                request.test(),
                new MarketingAudienceFilter(
                        request.appVersionMin(),
                        request.appVersionMax(),
                        request.activeWithinDays(),
                        request.inactiveForDays()),
                request.confirmCount(),
                request.idempotencyKey(),
                ClientIp.of(httpRequest));
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(new MarketingPushAcceptedResponse(campaign.id(), campaign.status()));
    }

    @Override
    @GetMapping
    public CursorPage<MarketingPushResponse> list(
            @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer size) {
        CursorPage<MarketingCampaignSummary> page = listMarketingCampaigns.list(cursor, size);
        return new CursorPage<>(
                page.content().stream().map(MarketingPushResponse::from).toList(),
                page.nextCursor(),
                page.hasNext(),
                page.totalElements());
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }

    /**
     * 보내기 요청. 제목·본문은 운영자가 입력한 부분이다 — "(광고) "와 수신거부 꼬리말은 서버가 붙인다. 빈 값·길이는
     * 도메인이 코드와 함께 가른다(400 {@code TITLE_BLANK} 등). 여기에 제약을 겹쳐 두면 코드 없는 400이 먼저 나가 화면이
     * 어느 칸이 틀렸는지 모른다.
     *
     * <p>{@code confirmCount}는 운영자가 확인 창에 입력한 받는 사람 수, {@code idempotencyKey}는 화면이 보내기 한 번마다
     * 만드는 열쇠다(UUID 권장, 100자 이하).
     *
     * <p>대상 좁히기 네 칸은 모두 고를 수 있다. 받는 사람 수를 볼 때 건 조건과 같아야 {@code confirmCount}가 맞는다.
     */
    public record MarketingPushSendRequest(
            String title,
            String body,
            // 빠뜨리면 기본값 false가 "실제 발송"이 된다. 시험인지 아닌지는 화면이 반드시 말해야 한다.
            @NotNull Boolean test,
            @NotNull Long confirmCount,
            String idempotencyKey,
            String appVersionMin,
            String appVersionMax,
            Integer activeWithinDays,
            Integer inactiveForDays) {}

    public record MarketingPushAcceptedResponse(UUID id, MarketingCampaignStatus status) {}

    public record QuietHoursResponse(String start, String end, String zone) {
        static QuietHoursResponse from(QuietHours quietHours) {
            return new QuietHoursResponse(
                    HOUR_MINUTE.format(quietHours.start()),
                    HOUR_MINUTE.format(quietHours.end()),
                    quietHours.operatorZone().getId());
        }
    }

    /** 보낼 때 건 대상 좁히기 조건. 좁히지 않은 캠페인은 네 칸이 모두 {@code null}이다. */
    public record MarketingAudienceFilterResponse(
            String appVersionMin, String appVersionMax, Integer activeWithinDays, Integer inactiveForDays) {
        static MarketingAudienceFilterResponse from(MarketingAudienceFilter filter) {
            return new MarketingAudienceFilterResponse(
                    filter.appVersionMin(),
                    filter.appVersionMax(),
                    filter.activeWithinDays(),
                    filter.inactiveForDays());
        }
    }

    public record MarketingAudienceResponse(
            long recipients,
            long testRecipients,
            QuietHoursResponse quietHours,
            boolean sendableNow,
            int titleMaxLength,
            int bodyMaxLength) {
        static MarketingAudienceResponse from(MarketingAudience audience) {
            return new MarketingAudienceResponse(
                    audience.recipients(),
                    audience.testRecipients(),
                    QuietHoursResponse.from(audience.quietHours()),
                    audience.sendableNow(),
                    audience.titleMaxLength(),
                    audience.bodyMaxLength());
        }
    }

    /**
     * 보낸 기록 한 줄. {@code title}·{@code body}는 입력한 그대로, {@code finalTitle}·{@code finalBody}는 실제로 나간
     * 문구다. {@code skipped}는 접수 뒤 동의를 끄거나 자기 시간대가 야간이 되어 보내지 않은 수다 — {@code targeted}에서
     * 셋을 빼면 아직 보내지 않은 수가 남는다. {@code opened}는 받은 사람이 푸시를 눌러 앱을 연 수(한 사람 한 번)이고,
     * {@code filter}는 보낼 때 건 대상 좁히기 조건이다.
     */
    public record MarketingPushResponse(
            UUID id,
            String title,
            String body,
            String finalTitle,
            String finalBody,
            boolean test,
            MarketingAudienceFilterResponse filter,
            String requestedByEmail,
            Instant createdAt,
            MarketingCampaignStatus status,
            long targeted,
            long delivered,
            long failed,
            long skipped,
            long opened) {
        static MarketingPushResponse from(MarketingCampaignSummary summary) {
            MarketingCampaign campaign = summary.campaign();
            return new MarketingPushResponse(
                    campaign.id(),
                    campaign.title(),
                    campaign.body(),
                    campaign.finalTitle(),
                    campaign.finalBody(),
                    campaign.test(),
                    MarketingAudienceFilterResponse.from(campaign.filter()),
                    summary.requestedByEmail(),
                    campaign.createdAt(),
                    campaign.status(),
                    campaign.targeted(),
                    campaign.delivered(),
                    campaign.failed(),
                    campaign.skipped(),
                    campaign.opened());
        }
    }
}
