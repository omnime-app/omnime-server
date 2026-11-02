package com.jaeychoi.omnime.domain.admin.marketing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 대상 좁히기의 검사와 판정을 고정한다. 화면이 막는다고 서버가 믿지 않는다. */
class MarketingAudienceFilterTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-11-02");

    @Test
    @DisplayName("버전은 숫자로 비교하고 최소·최대를 둘 다 포함한다 — 1.10은 1.9보다 높다")
    void comparesVersionsNumericallyAndInclusively() {
        MarketingAudienceFilter filter = new MarketingAudienceFilter("1.9", "1.12.0", null, null);

        assertThat(filter.matches(person("1.9.0", null), TODAY)).isTrue();
        assertThat(filter.matches(person("1.10.3", null), TODAY)).isTrue();
        assertThat(filter.matches(person("1.12", null), TODAY)).isTrue();
        assertThat(filter.matches(person("1.8.9", null), TODAY)).isFalse();
        assertThat(filter.matches(person("1.12.1", null), TODAY)).isFalse();
    }

    @Test
    @DisplayName("버전 조건이 있으면 버전을 모르거나 읽을 수 없는 사람은 빠진다")
    void dropsUnknownVersionsOnlyWhenAVersionIsAsked() {
        MarketingAudienceFilter filter = new MarketingAudienceFilter("1.0", null, null, null);

        assertThat(filter.matches(person(null, null), TODAY)).isFalse();
        assertThat(filter.matches(person("beta", null), TODAY)).isFalse();
        assertThat(MarketingAudienceFilter.NONE.matches(person(null, null), TODAY))
                .isTrue();
    }

    @Test
    @DisplayName("N일 안에 쓴 사람은 오늘 포함 N일, N일 넘게 안 쓴 사람은 그 나머지와 기록 없는 사람이다")
    void splitsActivityAtTheSameBoundary() {
        MarketingAudienceFilter active = new MarketingAudienceFilter(null, null, 7, null);
        MarketingAudienceFilter inactive = new MarketingAudienceFilter(null, null, null, 7);

        assertThat(active.matches(person(null, TODAY), TODAY)).isTrue();
        assertThat(active.matches(person(null, TODAY.minusDays(6)), TODAY)).isTrue();
        assertThat(active.matches(person(null, TODAY.minusDays(7)), TODAY)).isFalse();
        assertThat(active.matches(person(null, null), TODAY)).isFalse();
        assertThat(inactive.matches(person(null, TODAY.minusDays(6)), TODAY)).isFalse();
        assertThat(inactive.matches(person(null, TODAY.minusDays(7)), TODAY)).isTrue();
        assertThat(inactive.matches(person(null, null), TODAY)).isTrue();
    }

    @Test
    @DisplayName("두 날 수를 함께 주면 그 사이만 남는다")
    void keepsOnlyTheWindowBetweenTwoDayCounts() {
        MarketingAudienceFilter between = new MarketingAudienceFilter(null, null, 30, 7);

        assertThat(between.matches(person(null, TODAY.minusDays(3)), TODAY)).isFalse();
        assertThat(between.matches(person(null, TODAY.minusDays(10)), TODAY)).isTrue();
        assertThat(between.matches(person(null, TODAY.minusDays(30)), TODAY)).isFalse();
        assertThat(between.matches(person(null, null), TODAY)).isFalse();
    }

    @Test
    @DisplayName("말이 안 되는 조건은 코드와 함께 막는다")
    void rejectsMeaninglessConditionsWithCodes() {
        assertCode(() -> new MarketingAudienceFilter("1.x", null, null, null), "APP_VERSION_INVALID");
        assertCode(() -> new MarketingAudienceFilter(null, "1.2.3.4", null, null), "APP_VERSION_INVALID");
        assertCode(() -> new MarketingAudienceFilter("1.12", "1.9", null, null), "APP_VERSION_RANGE_EMPTY");
        assertCode(() -> new MarketingAudienceFilter(null, null, 0, null), "ACTIVITY_DAYS_INVALID");
        assertCode(() -> new MarketingAudienceFilter(null, null, null, 3651), "ACTIVITY_DAYS_INVALID");
        assertCode(() -> new MarketingAudienceFilter(null, null, 7, 7), "ACTIVITY_RANGE_EMPTY");
        assertCode(() -> new MarketingAudienceFilter(null, null, 7, 30), "ACTIVITY_RANGE_EMPTY");
    }

    @Test
    @DisplayName("빈 버전 글은 조건이 없는 것이고, 앞뒤 공백은 걷는다")
    void treatsBlankVersionsAsAbsent() {
        MarketingAudienceFilter filter = new MarketingAudienceFilter(" ", " 1.12.0 ", null, null);

        assertThat(filter.appVersionMin()).isNull();
        assertThat(filter.appVersionMax()).isEqualTo("1.12.0");
        assertThat(new MarketingAudienceFilter("", null, null, null).narrows()).isFalse();
    }

    private static MarketingAudienceRepository.Candidate person(String appVersion, LocalDate lastActiveDay) {
        return new MarketingAudienceRepository.Candidate(UUID.randomUUID(), "Asia/Seoul", appVersion, lastActiveDay);
    }

    private static void assertCode(Runnable build, String code) {
        assertThatThrownBy(build::run)
                .isInstanceOfSatisfying(InvalidMarketingPushException.class, e -> assertThat(e.code())
                        .isEqualTo(code));
    }
}
