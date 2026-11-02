package com.jaeychoi.omnime.infrastructure.persistence.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.admin.marketing.MarketingAudienceFilter;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingAudienceRepository;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingCampaign;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingCampaignRepository;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingCampaignStatus;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingCampaignSummary;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingDeliveryOutcome;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingPushDraft;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 광고성 푸시의 두 어댑터를 <b>실제 Postgres에</b> 걸어 본다. 손으로 쓴 SQL이라 컬럼 이름 하나가 틀려도 컴파일은
 * 통과한다.
 *
 * <p>못 박는 것은 넷이다 — 후보 질의가 동의·기기·시험 계정·탈퇴를 정책과 같은 뜻으로 읽는 것, 같은 열쇠가 두 번
 * 들어와도 캠페인이 하나인 것, 가져간 사람을 다시 가져가지 않는 것, 같은 사람의 결과가 두 번 세어지지 않고 남은
 * 사람이 없으면 캠페인이 끝나는 것.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class MarketingPushBoundaryTest {

    private static final Instant NOW = Instant.parse("2026-10-02T03:00:00Z");
    private static final Instant AGREED_AT = Instant.parse("2026-09-01T00:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private MarketingAudienceRepository audience;
    private MarketingCampaignRepository campaigns;
    private UUID adminId;

    @BeforeEach
    void setUp() {
        audience = new JdbcMarketingAudienceRepository(jdbc);
        campaigns = new JdbcMarketingCampaignRepository(jdbc, new TransactionTemplate(transactionManager));
        jdbc.update("DELETE FROM marketing_push_recipients");
        jdbc.update("DELETE FROM marketing_push_campaigns");
        jdbc.update("DELETE FROM users");
        adminId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role) VALUES (?, ?, 'x', 'OPERATOR')",
                adminId,
                "operator-" + adminId + "@omnime.app");
    }

    @Test
    @DisplayName("후보는 동의 + 마케팅 푸시 켬 + 마스터 켬 + APNs 기기 + 탈퇴 아님이고, 시험 계정은 따로 센다")
    void narrowsCandidatesTheWayThePolicyReadsConsent() {
        UUID consenting = user("Asia/Seoul", false);
        consent(consenting, true, true, AGREED_AT);
        apns(consenting);
        UUID noSettingsRow = user("Asia/Seoul", false);
        apns(noSettingsRow);
        UUID noConsent = user("Asia/Seoul", false);
        consent(noConsent, true, true, null);
        apns(noConsent);
        UUID marketingPushOff = user("Asia/Seoul", false);
        consent(marketingPushOff, true, false, AGREED_AT);
        apns(marketingPushOff);
        UUID masterOff = user("Asia/Seoul", false);
        consent(masterOff, false, true, AGREED_AT);
        apns(masterOff);
        UUID noDevice = user("Asia/Seoul", false);
        consent(noDevice, true, true, AGREED_AT);
        UUID fcmOnly = user("Asia/Seoul", false);
        consent(fcmOnly, true, true, AGREED_AT);
        device(fcmOnly, "FCM");
        UUID withdrawn = user("Asia/Seoul", false);
        consent(withdrawn, true, true, AGREED_AT);
        apns(withdrawn);
        jdbc.update("UPDATE users SET deleted_at = NOW() WHERE id = ?", withdrawn);
        UUID consentingTest = user("America/New_York", true);
        consent(consentingTest, true, true, AGREED_AT);
        apns(consentingTest);
        UUID nonConsentingTest = user("Asia/Seoul", true);
        consent(nonConsentingTest, true, true, null);
        apns(nonConsentingTest);

        assertThat(audience.candidates(false))
                .containsExactly(new MarketingAudienceRepository.Candidate(consenting, "Asia/Seoul", null, null));
        assertThat(audience.candidates(true))
                .containsExactly(
                        new MarketingAudienceRepository.Candidate(consentingTest, "America/New_York", null, null));
    }

    @Test
    @DisplayName("후보의 앱 버전은 마지막으로 받은 이벤트의 버전, 마지막 사용일은 가장 늦은 활성 날짜다")
    void readsTheLatestAppVersionAndTheLastActiveDay() {
        UUID person = user("Asia/Seoul", false);
        consent(person, true, true, AGREED_AT);
        apns(person);
        event(person, "1.11.0", NOW.minusSeconds(7200));
        event(person, "1.12.0", NOW.minusSeconds(3600));
        event(person, null, NOW);
        activity(person, "2026-09-20");
        activity(person, "2026-10-01");

        assertThat(audience.candidates(false))
                .containsExactly(new MarketingAudienceRepository.Candidate(
                        person, "Asia/Seoul", "1.12.0", LocalDate.parse("2026-10-01")));
    }

    @Test
    @DisplayName("대상 조건과 열람 수가 캠페인 기록에 남는다")
    void storesTheConditionAndStartsTheOpenCountAtZero() {
        UUID user = user("Asia/Seoul", false);
        MarketingAudienceFilter filter = new MarketingAudienceFilter("1.10", "1.12.0", 30, 7);
        campaigns.createIfAbsent(
                MarketingCampaign.start(
                        new MarketingPushDraft("새 테마", "골라 보세요"), false, filter, adminId, "key-1", 1, NOW),
                List.of(user));

        assertThat(only().filter()).isEqualTo(filter);
        assertThat(only().opened()).isZero();
    }

    @Test
    @DisplayName("열람은 실제로 닿은 받는 사람만, 한 사람 한 번만 센다")
    void countsAnOpenOncePerDeliveredRecipient() {
        UUID delivered = user("Asia/Seoul", false);
        UUID failed = user("Asia/Seoul", false);
        UUID pending = user("Asia/Seoul", false);
        UUID stranger = user("Asia/Seoul", false);
        MarketingCampaign created = campaigns.createIfAbsent(campaign("key-1", 3), List.of(delivered, failed, pending));
        campaigns.claimPending(2, NOW, NOW.minusSeconds(600));
        campaigns.recordOutcome(created.id(), delivered, MarketingDeliveryOutcome.DELIVERED, NOW);
        campaigns.recordOutcome(created.id(), failed, MarketingDeliveryOutcome.FAILED, NOW);

        assertThat(campaigns.recordOpen(created.id(), delivered, NOW)).isTrue();
        assertThat(campaigns.recordOpen(created.id(), delivered, NOW.plusSeconds(5)))
                .isFalse();
        assertThat(campaigns.recordOpen(created.id(), failed, NOW)).isFalse();
        assertThat(campaigns.recordOpen(created.id(), pending, NOW)).isFalse();
        assertThat(campaigns.recordOpen(created.id(), stranger, NOW)).isFalse();
        assertThat(campaigns.recordOpen(UUID.randomUUID(), delivered, NOW)).isFalse();

        assertThat(only().opened()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT opened_at FROM marketing_push_recipients WHERE campaign_id = ? AND user_id = ?",
                        Timestamp.class,
                        created.id(),
                        delivered))
                .isEqualTo(Timestamp.from(NOW));
    }

    @Test
    @DisplayName("연 사람이 지워져도 열람 수는 남는다")
    void keepsTheOpenCountWhenTheOpenerIsDeleted() {
        UUID user = user("Asia/Seoul", false);
        MarketingCampaign created = campaigns.createIfAbsent(campaign("key-1", 1), List.of(user));
        campaigns.claimPending(10, NOW, NOW.minusSeconds(600));
        campaigns.recordOutcome(created.id(), user, MarketingDeliveryOutcome.DELIVERED, NOW);
        campaigns.recordOpen(created.id(), user, NOW);

        jdbc.update("DELETE FROM users WHERE id = ?", user);

        assertThat(only().opened()).isEqualTo(1);
    }

    @Test
    @DisplayName("같은 열쇠로 두 번 만들면 처음 캠페인을 돌려주고 받는 사람을 다시 쓰지 않는다")
    void createsOneCampaignPerIdempotencyKey() {
        UUID first = user("Asia/Seoul", false);
        UUID second = user("Asia/Seoul", false);
        MarketingCampaign created = campaigns.createIfAbsent(campaign("key-1", 2), List.of(first, second));

        MarketingCampaign again = campaigns.createIfAbsent(campaign("key-1", 1), List.of(first));

        assertThat(again.id()).isEqualTo(created.id());
        assertThat(count("SELECT count(*) FROM marketing_push_campaigns")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM marketing_push_recipients")).isEqualTo(2);
        assertThat(campaigns.findByIdempotencyKey("key-1")).contains(created);
    }

    @Test
    @DisplayName("가져간 사람은 다시 가져가지 않고, 오래 결과가 없으면 다시 가져간다")
    void claimsEachRecipientOnceUntilTheClaimGoesStale() {
        UUID first = user("Asia/Seoul", false);
        UUID second = user("Europe/London", false);
        MarketingCampaign created = campaigns.createIfAbsent(campaign("key-1", 2), List.of(first, second));

        List<MarketingCampaignRepository.Claimed> claimed = campaigns.claimPending(10, NOW, NOW.minusSeconds(600));

        assertThat(claimed).hasSize(2);
        assertThat(claimed.getFirst().title()).isEqualTo("새 테마");
        assertThat(claimed)
                .extracting(MarketingCampaignRepository.Claimed::timezone)
                .containsExactlyInAnyOrder("Asia/Seoul", "Europe/London");
        assertThat(claimed).allSatisfy(each -> assertThat(each.campaignId()).isEqualTo(created.id()));
        assertThat(campaigns.claimPending(10, NOW, NOW.minusSeconds(600))).isEmpty();
        Instant later = NOW.plusSeconds(601);
        assertThat(campaigns.claimPending(10, later, later.minusSeconds(600))).hasSize(2);
    }

    @Test
    @DisplayName("결과는 한 사람에 한 번만 세고, 남은 사람이 없으면 DONE으로 끝낸다")
    void countsEachOutcomeOnceAndFinishesTheCampaign() {
        UUID first = user("Asia/Seoul", false);
        UUID second = user("Asia/Seoul", false);
        UUID third = user("Asia/Seoul", false);
        MarketingCampaign created = campaigns.createIfAbsent(campaign("key-1", 3), List.of(first, second, third));
        campaigns.claimPending(10, NOW, NOW.minusSeconds(600));

        campaigns.recordOutcome(created.id(), first, MarketingDeliveryOutcome.DELIVERED, NOW);
        campaigns.recordOutcome(created.id(), first, MarketingDeliveryOutcome.FAILED, NOW);
        campaigns.recordOutcome(created.id(), second, MarketingDeliveryOutcome.FAILED, NOW);
        assertThat(only().status()).isEqualTo(MarketingCampaignStatus.SENDING);
        campaigns.recordOutcome(created.id(), third, MarketingDeliveryOutcome.SKIPPED, NOW);

        MarketingCampaign finished = only();
        assertThat(finished.delivered()).isEqualTo(1);
        assertThat(finished.failed()).isEqualTo(1);
        assertThat(finished.skipped()).isEqualTo(1);
        assertThat(finished.status()).isEqualTo(MarketingCampaignStatus.DONE);
    }

    @Test
    @DisplayName("모두 시도했는데 한 사람에게도 닿지 않았으면 FAILED다")
    void marksACampaignThatReachedNoOneAsFailed() {
        UUID only = user("Asia/Seoul", false);
        MarketingCampaign created = campaigns.createIfAbsent(campaign("key-1", 1), List.of(only));
        campaigns.claimPending(10, NOW, NOW.minusSeconds(600));

        campaigns.recordOutcome(created.id(), only, MarketingDeliveryOutcome.FAILED, NOW);

        assertThat(only().status()).isEqualTo(MarketingCampaignStatus.FAILED);
    }

    @Test
    @DisplayName("기록은 새것부터, 보낸 관리자 이메일은 가리고, 총 건수를 함께 센다")
    void pagesHistoryNewestFirstWithAMaskedSender() {
        UUID user = user("Asia/Seoul", false);
        MarketingCampaign older = campaigns.createIfAbsent(campaignAt("key-1", NOW.minusSeconds(60)), List.of(user));
        MarketingCampaign newer = campaigns.createIfAbsent(campaignAt("key-2", NOW), List.of(user));

        CursorPage<MarketingCampaignSummary> first = campaigns.findPage(null, 1);
        CursorPage<MarketingCampaignSummary> second = campaigns.findPage(first.nextCursor(), 1);

        assertThat(first.content().getFirst().campaign().id()).isEqualTo(newer.id());
        assertThat(first.content().getFirst().requestedByEmail()).isEqualTo("op****@omnime.app");
        assertThat(first.hasNext()).isTrue();
        assertThat(first.totalElements()).contains(2L);
        assertThat(second.content().getFirst().campaign().id()).isEqualTo(older.id());
        assertThat(second.hasNext()).isFalse();
    }

    /** 받는 사람 행은 작업의 줄이라 사용자와 함께 사라지지만, 기록의 숫자는 캠페인 행에 남는다. */
    @Test
    @DisplayName("받은 사람이 지워져도 캠페인의 기록은 남는다")
    void keepsTheHistoryWhenARecipientIsDeleted() {
        UUID user = user("Asia/Seoul", false);
        MarketingCampaign created = campaigns.createIfAbsent(campaign("key-1", 1), List.of(user));
        campaigns.claimPending(10, NOW, NOW.minusSeconds(600));
        campaigns.recordOutcome(created.id(), user, MarketingDeliveryOutcome.DELIVERED, NOW);

        jdbc.update("DELETE FROM users WHERE id = ?", user);

        MarketingCampaign kept = only();
        assertThat(kept.targeted()).isEqualTo(1);
        assertThat(kept.delivered()).isEqualTo(1);
    }

    private MarketingCampaign only() {
        return campaigns.findPage(null, 10).content().getFirst().campaign();
    }

    private MarketingCampaign campaign(String key, long targeted) {
        return MarketingCampaign.start(
                new MarketingPushDraft("새 테마", "골라 보세요"),
                false,
                MarketingAudienceFilter.NONE,
                adminId,
                key,
                targeted,
                NOW);
    }

    private MarketingCampaign campaignAt(String key, Instant createdAt) {
        return MarketingCampaign.start(
                new MarketingPushDraft("새 테마", "골라 보세요"),
                false,
                MarketingAudienceFilter.NONE,
                adminId,
                key,
                1,
                createdAt);
    }

    private UUID user(String timezone, boolean test) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, nickname, timezone, is_test) VALUES (?, ?, ?, ?)",
                id,
                "광고-" + id.toString().substring(0, 8),
                timezone,
                test);
        return id;
    }

    private void consent(UUID userId, boolean pushEnabled, boolean marketingPushEnabled, Instant agreedAt) {
        jdbc.update(
                """
                INSERT INTO notification_settings (user_id, push_enabled, marketing_push_enabled, marketing_agreed_at)
                VALUES (?, ?, ?, ?)
                """,
                userId,
                pushEnabled,
                marketingPushEnabled,
                agreedAt == null ? null : Timestamp.from(agreedAt));
    }

    private void event(UUID userId, String appVersion, Instant receivedAt) {
        jdbc.update(
                """
                INSERT INTO analytics_events (id, client_event_id, user_id, name, occurred_at, received_at, app_version)
                VALUES (?, ?, ?, 'app_opened', ?, ?, ?)
                """,
                UUID.randomUUID(),
                UUID.randomUUID(),
                userId,
                Timestamp.from(receivedAt),
                Timestamp.from(receivedAt),
                appVersion);
    }

    private void activity(UUID userId, String day) {
        jdbc.update("INSERT INTO user_daily_activity (user_id, day) VALUES (?, ?)", userId, Date.valueOf(day));
    }

    private void apns(UUID userId) {
        device(userId, "APNS");
    }

    private void device(UUID userId, String provider) {
        jdbc.update(
                """
                INSERT INTO push_device_tokens (id, user_id, provider, platform, environment, token)
                VALUES (?, ?, ?, 'IOS', 'SANDBOX', ?)
                """,
                UUID.randomUUID(),
                userId,
                provider,
                "token-" + UUID.randomUUID());
    }

    private long count(String sql) {
        Long value = jdbc.queryForObject(sql, Long.class);
        return value == null ? 0 : value;
    }
}
