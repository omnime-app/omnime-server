package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.user.notification.InMemoryNotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettings;

/**
 * 설정 화면이 거짓말을 하지 않는지 여기서 정해진다. 사용자가 끈 갈래로 알림이 나가면 그 화면의
 * 스위치는 아무 뜻도 없는 것이 되고, 마케팅성이라면 법적 문제이기도 하다.
 */
class SettingsPushRecipientPolicyTest {

    private static final Instant AGREED_AT = Instant.parse("2026-09-03T00:00:00Z");

    private final UUID userId = UUID.randomUUID();
    private final InMemoryNotificationSettings settings = new InMemoryNotificationSettings();
    private final SettingsPushRecipientPolicy policy = new SettingsPushRecipientPolicy(settings);

    /** 설정 행은 최초 조회 때 생긴다. 아직 없다고 알림을 막으면 가입 직후가 통째로 조용해진다. */
    @Test
    void treatsAUserWithoutSettingsAsAcceptingEveryCategoryButMarketing() {
        for (NotificationCategory category : NotificationCategory.values()) {
            if (category != NotificationCategory.MARKETING) {
                assertThat(policy.acceptsPush(userId, category)).isTrue();
            }
        }
    }

    /** 행이 없다는 것은 동의한 적이 없다는 것이다. 광고성 정보는 동의가 먼저다. */
    @Test
    void refusesMarketingPushToAUserWhoNeverStoredSettings() {
        assertThat(policy.acceptsPush(userId, NotificationCategory.MARKETING)).isFalse();
    }

    @Test
    void refusesEveryCategoryWhileTheMasterSwitchIsOff() {
        settings.save(new NotificationSettings(userId, false, true, true, true, true, null));

        for (NotificationCategory category : NotificationCategory.values()) {
            assertThat(policy.acceptsPush(userId, category)).isFalse();
        }
    }

    /** 마스터 하나로는 답할 수 없는 상태. 일정 시작 알림은 받고 제안은 그만 받겠다는 것이다. */
    @Test
    void answersPerCategoryWhileTheMasterSwitchIsOn() {
        settings.save(new NotificationSettings(userId, true, false, true, false, true, null));

        assertThat(policy.acceptsPush(userId, NotificationCategory.REQUESTED_ANALYSIS))
                .isFalse();
        assertThat(policy.acceptsPush(userId, NotificationCategory.EVENT_REMINDER))
                .isTrue();
        assertThat(policy.acceptsPush(userId, NotificationCategory.HELD_REQUEST))
                .isFalse();
    }

    /** 모임 갈래를 끄면 모임 알림만 멈춘다. 마스터가 꺼져 있으면 켜 둔 모임 갈래도 소용없다. */
    @Test
    void answersTheTeamCategoryFromItsOwnSwitchUnderTheMaster() {
        settings.save(new NotificationSettings(userId, true, true, true, true, true, null, true, false));

        assertThat(policy.acceptsPush(userId, NotificationCategory.TEAM)).isFalse();
        assertThat(policy.acceptsPush(userId, NotificationCategory.SHARED_CHALLENGE))
                .isTrue();

        settings.save(new NotificationSettings(userId, false, true, true, true, true, null, true, true));

        assertThat(policy.acceptsPush(userId, NotificationCategory.TEAM)).isFalse();
    }

    /** "근무 종료 후 연장 여부 묻기"를 끄면 그 알림만 멈춘다. 근무표 알림(모임 갈래)은 그대로 온다. */
    @Test
    void answersTheShiftOvertimeAskFromItsOwnSwitchUnderTheMaster() {
        settings.save(new NotificationSettings(userId, true, true, true, true, true, null, true, true, false));

        assertThat(policy.acceptsPush(userId, NotificationCategory.SHIFT_OVERTIME_ASK))
                .isFalse();
        assertThat(policy.acceptsPush(userId, NotificationCategory.TEAM)).isTrue();

        settings.save(new NotificationSettings(userId, false, true, true, true, true, null, true, true, true));

        assertThat(policy.acceptsPush(userId, NotificationCategory.SHIFT_OVERTIME_ASK))
                .isFalse();
    }

    /**
     * 광고성 정보만 조건이 둘이다. 동의 없이 나가면 스위치가 켜져 있었다는 것은 변명이 되지 않는다 —
     * 동의는 채널과 무관한 의사표시고, 스위치는 그중 푸시로도 받을지일 뿐이다.
     */
    @Test
    void refusesMarketingPushWithoutTheConsentEvenIfTheSwitchIsOn() {
        settings.save(new NotificationSettings(userId, true, true, true, true, true, null));

        assertThat(policy.acceptsPush(userId, NotificationCategory.MARKETING)).isFalse();
    }

    @Test
    void refusesMarketingPushWhenTheChannelIsOffEvenWithTheConsent() {
        settings.save(new NotificationSettings(userId, true, true, true, true, false, AGREED_AT));

        assertThat(policy.acceptsPush(userId, NotificationCategory.MARKETING)).isFalse();
    }

    @Test
    void sendsMarketingPushOnlyWhenTheConsentAndTheChannelAgree() {
        settings.save(new NotificationSettings(userId, true, true, true, true, true, AGREED_AT));

        assertThat(policy.acceptsPush(userId, NotificationCategory.MARKETING)).isTrue();
    }
}
