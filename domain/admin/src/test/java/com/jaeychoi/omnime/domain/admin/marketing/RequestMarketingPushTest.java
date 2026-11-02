package com.jaeychoi.omnime.domain.admin.marketing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminAuditLog;
import com.jaeychoi.omnime.domain.admin.InMemoryAdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

/** 누구에게 가는지, 언제 막히는지, 두 번 눌러도 한 번인지를 고정한다. */
class RequestMarketingPushTest {

    private static final Instant SEOUL_NOON = Instant.parse("2026-10-02T12:00:00+09:00");
    private static final Instant SEOUL_NIGHT = Instant.parse("2026-10-02T21:30:00+09:00");
    private static final String IP = "203.0.113.7";

    private final UUID adminId = UUID.randomUUID();
    private final MarketingAudienceFixture people = new MarketingAudienceFixture();
    private final InMemoryMarketingCampaigns campaigns = new InMemoryMarketingCampaigns();
    private final InMemoryAdminAuditLogRepository logs = new InMemoryAdminAuditLogRepository();

    @Test
    @DisplayName("실제 발송은 동의한 사람에게만, 시험 계정은 빼고 간다")
    void sendsOnlyToConsentingRealUsers() {
        UUID consenting = people.consentingUser("Asia/Seoul");
        people.nonConsentingUser();
        people.consentingTestAccount();

        MarketingCampaign campaign =
                at(SEOUL_NOON).request(adminId, "제목", "본문", false, MarketingAudienceFilter.NONE, 1, "key-1", IP);

        assertThat(campaigns.recipientsOf(campaign.id())).containsExactly(consenting);
        assertThat(campaign.targeted()).isEqualTo(1);
        assertThat(campaign.test()).isFalse();
    }

    /** 2026-10-02 결정. 시험이라도 동의하지 않은 계정에는 광고가 가지 않는다. */
    @Test
    @DisplayName("시험 발송은 동의한 시험 계정에게만 간다 — 동의하지 않은 시험 계정은 빠진다")
    void sendsATestOnlyToConsentingTestAccounts() {
        UUID consentingTest = people.consentingTestAccount();
        UUID nonConsentingTest = people.nonConsentingTestAccount();
        people.consentingUser("Asia/Seoul");

        MarketingCampaign campaign =
                at(SEOUL_NOON).request(adminId, "제목", "본문", true, MarketingAudienceFilter.NONE, 1, "key-1", IP);

        assertThat(campaigns.recipientsOf(campaign.id()))
                .containsExactly(consentingTest)
                .doesNotContain(nonConsentingTest);
        assertThat(campaign.test()).isTrue();
    }

    @Test
    @DisplayName("동의한 시험 계정이 없으면 시험 발송은 NO_RECIPIENTS다")
    void refusesATestWhenNoTestAccountConsented() {
        people.nonConsentingTestAccount();

        assertThatThrownBy(() ->
                        at(SEOUL_NOON).request(adminId, "제목", "본문", true, MarketingAudienceFilter.NONE, 0, "key-1", IP))
                .isInstanceOfSatisfying(MarketingPushRejectedException.class, e -> assertThat(e.reason())
                        .isEqualTo(MarketingPushRejectedException.Reason.NO_RECIPIENTS));
        assertThat(campaigns.size()).isZero();
    }

    @Test
    @DisplayName("서울이 야간이면 실제 발송도 시험 발송도 QUIET_HOURS다")
    void refusesEverySendDuringQuietHoursInSeoul() {
        people.consentingUser("America/New_York");
        people.consentingTestAccount();

        assertThatThrownBy(() -> at(SEOUL_NIGHT)
                        .request(adminId, "제목", "본문", false, MarketingAudienceFilter.NONE, 1, "key-1", IP))
                .isInstanceOfSatisfying(MarketingPushRejectedException.class, e -> assertThat(e.reason())
                        .isEqualTo(MarketingPushRejectedException.Reason.QUIET_HOURS));
        assertThatThrownBy(() -> at(SEOUL_NIGHT)
                        .request(adminId, "제목", "본문", true, MarketingAudienceFilter.NONE, 1, "key-2", IP))
                .isInstanceOfSatisfying(MarketingPushRejectedException.class, e -> assertThat(e.reason())
                        .isEqualTo(MarketingPushRejectedException.Reason.QUIET_HOURS));
    }

    @Test
    @DisplayName("자기 시간대가 야간인 사람은 받는 사람에서 빠진다")
    void leavesOutWhoeverIsInTheirOwnNight() {
        UUID seoul = people.consentingUser("Asia/Seoul");
        people.consentingUser("America/New_York");

        MarketingCampaign campaign =
                at(SEOUL_NOON).request(adminId, "제목", "본문", false, MarketingAudienceFilter.NONE, 1, "key-1", IP);

        assertThat(campaigns.recipientsOf(campaign.id())).containsExactly(seoul);
    }

    @Test
    @DisplayName("확인한 수가 지금 센 수와 다르면 AUDIENCE_CHANGED와 함께 지금 수를 준다")
    void refusesWhenTheConfirmedCountIsStale() {
        people.consentingUser("Asia/Seoul");
        people.consentingUser("Asia/Seoul");

        assertThatThrownBy(() -> at(SEOUL_NOON)
                        .request(adminId, "제목", "본문", false, MarketingAudienceFilter.NONE, 3, "key-1", IP))
                .isInstanceOfSatisfying(MarketingPushRejectedException.class, e -> {
                    assertThat(e.reason()).isEqualTo(MarketingPushRejectedException.Reason.AUDIENCE_CHANGED);
                    assertThat(e.currentRecipients()).isEqualTo(2);
                });
        assertThat(campaigns.size()).isZero();
        assertThat(logs.appended()).isEmpty();
    }

    @Test
    @DisplayName("시험 발송의 확인 수는 시험 계정 수와 견준다")
    void comparesATestAgainstTheTestAccountCount() {
        people.consentingUser("Asia/Seoul");
        people.consentingUser("Asia/Seoul");
        people.consentingTestAccount();

        assertThatThrownBy(() ->
                        at(SEOUL_NOON).request(adminId, "제목", "본문", true, MarketingAudienceFilter.NONE, 2, "key-1", IP))
                .isInstanceOf(MarketingPushRejectedException.class);
        assertThat(at(SEOUL_NOON)
                        .request(adminId, "제목", "본문", true, MarketingAudienceFilter.NONE, 1, "key-2", IP)
                        .targeted())
                .isEqualTo(1);
    }

    /** 응답을 못 받은 화면이 다시 눌러도 두 번 나가지 않는다. 다시 누른 순간이 야간이어도 처음 것을 돌려준다. */
    @Test
    @DisplayName("같은 열쇠로 다시 보내면 처음 캠페인을 돌려주고 새로 쓰거나 기록하지 않는다")
    void returnsTheSameCampaignForTheSameIdempotencyKey() {
        people.consentingUser("Asia/Seoul");
        MarketingCampaign first =
                at(SEOUL_NOON).request(adminId, "제목", "본문", false, MarketingAudienceFilter.NONE, 1, "key-1", IP);

        MarketingCampaign again =
                at(SEOUL_NIGHT).request(adminId, "다른 제목", "본문", false, MarketingAudienceFilter.NONE, 99, "key-1", IP);

        assertThat(again.id()).isEqualTo(first.id());
        assertThat(campaigns.size()).isEqualTo(1);
        assertThat(logs.appended()).hasSize(1);
    }

    @Test
    @DisplayName("보낸 관리자·캠페인·시험 여부·받는 사람 수를 감사 기록에 남긴다")
    void auditsWhoSentWhatToHowMany() {
        people.consentingTestAccount();

        MarketingCampaign campaign =
                at(SEOUL_NOON).request(adminId, "제목", "본문", true, MarketingAudienceFilter.NONE, 1, "key-1", IP);

        AdminAuditLog log = logs.appended().getFirst();
        assertThat(log.adminId()).isEqualTo(adminId);
        assertThat(log.action()).isEqualTo(AdminAuditAction.SEND_MARKETING_PUSH);
        assertThat(log.targetType()).isEqualTo("marketing_push");
        assertThat(log.targetId()).isEqualTo(campaign.id());
        assertThat(log.detail()).isEqualTo("test=true targeted=1");
        assertThat(log.ip()).isEqualTo(IP);
    }

    @Test
    @DisplayName("문구가 틀리면 400 코드, 열쇠가 없어도 400 코드다")
    void rejectsAnInvalidDraftOrAMissingKey() {
        people.consentingUser("Asia/Seoul");

        assertThatThrownBy(() -> at(SEOUL_NOON)
                        .request(adminId, "가".repeat(41), "본문", false, MarketingAudienceFilter.NONE, 1, "key-1", IP))
                .isInstanceOfSatisfying(InvalidMarketingPushException.class, e -> assertThat(e.code())
                        .isEqualTo("TITLE_TOO_LONG"));
        assertThatThrownBy(() ->
                        at(SEOUL_NOON).request(adminId, "제목", "본문", false, MarketingAudienceFilter.NONE, 1, " ", IP))
                .isInstanceOfSatisfying(InvalidMarketingPushException.class, e -> assertThat(e.code())
                        .isEqualTo("IDEMPOTENCY_KEY_BLANK"));
    }

    @Test
    @DisplayName("캠페인에는 입력한 문구를 두고, 나갈 문구는 규칙으로 다시 만든다")
    void storesTheTypedCopyAndDerivesTheFinalOne() {
        people.consentingUser("Asia/Seoul");

        MarketingCampaign campaign =
                at(SEOUL_NOON).request(adminId, "새 테마", "골라 보세요", false, MarketingAudienceFilter.NONE, 1, "key-1", IP);

        assertThat(campaign.title()).isEqualTo("새 테마");
        assertThat(campaign.finalTitle()).isEqualTo("(광고) 새 테마");
        assertThat(campaign.finalBody()).isEqualTo("골라 보세요\n수신거부: 설정 › 알림");
        assertThat(campaign.status()).isEqualTo(MarketingCampaignStatus.SENDING);
    }

    @Test
    @DisplayName("대상 좁히기 조건에 맞는 사람에게만 가고, 조건은 캠페인과 감사 로그에 남는다")
    void narrowsByAppVersionAndLastUseAndRecordsTheCondition() {
        LocalDate today = LocalDate.parse("2026-10-02");
        UUID recentNew = people.consentingUser("1.12.0", today.minusDays(2));
        people.consentingUser("1.11.4", today.minusDays(2));
        people.consentingUser("1.12.1", today.minusDays(40));
        people.consentingUser(null, today);
        MarketingAudienceFilter filter = new MarketingAudienceFilter("1.12", null, 30, null);

        MarketingCampaign campaign = at(SEOUL_NOON).request(adminId, "제목", "본문", false, filter, 1, "key-1", IP);

        assertThat(campaigns.recipientsOf(campaign.id())).containsExactly(recentNew);
        assertThat(campaign.filter()).isEqualTo(filter);
        assertThat(logs.appended().getFirst().detail())
                .isEqualTo("test=false targeted=1 appVersionMin=1.12 activeWithinDays=30");
    }

    @Test
    @DisplayName("조건이 맞는 사람이 없으면 NO_RECIPIENTS다 — 동의한 사람이 있어도 좁히면 빈다")
    void refusesWhenTheNarrowedAudienceIsEmpty() {
        people.consentingUser("1.10.0", LocalDate.parse("2026-10-01"));

        assertThatThrownBy(() -> at(SEOUL_NOON)
                        .request(
                                adminId,
                                "제목",
                                "본문",
                                false,
                                new MarketingAudienceFilter("1.12", null, null, null),
                                0,
                                "key-1",
                                IP))
                .isInstanceOfSatisfying(MarketingPushRejectedException.class, e -> assertThat(e.reason())
                        .isEqualTo(MarketingPushRejectedException.Reason.NO_RECIPIENTS));
    }

    private RequestMarketingPush at(Instant now) {
        Clock clock = Clock.fixed(now, ZoneOffset.UTC);
        return new RequestMarketingPush(
                campaigns,
                new FindMarketingRecipients(people, people, QuietHours.STANDARD),
                QuietHours.STANDARD,
                new RecordAdminAction(logs, clock),
                clock);
    }
}
