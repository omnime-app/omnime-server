package com.jaeychoi.omnime.domain.admin.marketing;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 화면이 보여 주는 두 숫자가 보내기와 같은 판정에서 나오는지 본다. */
class GetMarketingAudienceTest {

    private final MarketingAudienceFixture people = new MarketingAudienceFixture();

    @Test
    @DisplayName("받는 사람과 시험 계정을 각각 동의한 사람만 센다")
    void countsOnlyConsentingPeopleOnEachSide() {
        people.consentingUser("Asia/Seoul");
        people.consentingUser("Asia/Seoul");
        people.nonConsentingUser();
        people.consentingUser("America/New_York");
        people.consentingTestAccount();
        people.nonConsentingTestAccount();

        MarketingAudience audience = at("2026-10-02T12:00:00+09:00").get(MarketingAudienceFilter.NONE);

        assertThat(audience.recipients()).isEqualTo(2);
        assertThat(audience.testRecipients()).isEqualTo(1);
        assertThat(audience.sendableNow()).isTrue();
        assertThat(audience.titleMaxLength()).isEqualTo(40);
        assertThat(audience.bodyMaxLength()).isEqualTo(120);
        assertThat(audience.quietHours()).isEqualTo(QuietHours.STANDARD);
    }

    @Test
    @DisplayName("서울이 야간이면 보낼 수 없다고 답한다")
    void saysItCannotSendDuringQuietHours() {
        assertThat(at("2026-10-02T22:00:00+09:00")
                        .get(MarketingAudienceFilter.NONE)
                        .sendableNow())
                .isFalse();
    }

    @Test
    @DisplayName("동의를 끈 사람은 다음 조회에서 빠진다")
    void dropsWhoeverWithdrewConsent() {
        var user = people.consentingUser("Asia/Seoul");
        people.withdrawConsent(user);

        assertThat(at("2026-10-02T12:00:00+09:00")
                        .get(MarketingAudienceFilter.NONE)
                        .recipients())
                .isZero();
    }

    @Test
    @DisplayName("좁히기 조건을 걸면 보내기와 같은 조건으로 센다")
    void countsWithTheSameNarrowingAsTheSend() {
        people.consentingUser("1.12.0", LocalDate.parse("2026-10-01"));
        people.consentingUser("1.12.0", LocalDate.parse("2026-08-01"));
        people.consentingUser(null, LocalDate.parse("2026-10-01"));

        MarketingAudience audience =
                at("2026-10-02T12:00:00+09:00").get(new MarketingAudienceFilter("1.12", null, 7, null));

        assertThat(audience.recipients()).isEqualTo(1);
    }

    private GetMarketingAudience at(String instant) {
        return new GetMarketingAudience(
                new FindMarketingRecipients(people, people, QuietHours.STANDARD),
                QuietHours.STANDARD,
                Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }
}
