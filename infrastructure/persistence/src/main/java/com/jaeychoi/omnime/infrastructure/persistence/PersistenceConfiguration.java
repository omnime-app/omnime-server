package com.jaeychoi.omnime.infrastructure.persistence;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.asset.AssetRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.inquiry.InquiryRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;
import com.jaeychoi.omnime.domain.integration.message.MessageSubscriptionRepository;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessageRepository;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.notice.NoticeRepository;
import com.jaeychoi.omnime.domain.policy.PolicyRepository;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettingsRepository;
import com.jaeychoi.omnime.domain.user.consent.UserConsentRepository;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsRepository;

/**
 * 엔티티와 Spring Data 리포지터리가 {@code app:api} 패키지 밖에 있어 자동 탐지 범위를 벗어난다.
 * 스캔 범위를 이 설정에서 명시한다.
 */
@Configuration
@EntityScan(basePackageClasses = PersistenceConfiguration.class)
@EnableJpaRepositories(basePackageClasses = PersistenceConfiguration.class)
public class PersistenceConfiguration {

    @Bean
    UserRepository userRepository(
            UserJpaRepository users,
            SocialIdentityJpaRepository identities,
            PlatformTransactionManager transactionManager) {
        return new JpaUserRepository(users, identities, new TransactionTemplate(transactionManager));
    }

    @Bean
    PolicyRepository policyRepository(PolicyJpaRepository policies) {
        return new JpaPolicyRepository(policies);
    }

    @Bean
    NoticeRepository noticeRepository(NoticeJpaRepository notices) {
        return new JpaNoticeRepository(notices);
    }

    @Bean
    InquiryRepository inquiryRepository(InquiryJpaRepository inquiries) {
        return new JpaInquiryRepository(inquiries);
    }

    @Bean
    NotificationSettingsRepository notificationSettingsRepository(
            NotificationSettingsJpaRepository notificationSettings) {
        return new JpaNotificationSettingsRepository(notificationSettings);
    }

    @Bean
    ScheduleRepository scheduleRepository(
            ScheduleJpaRepository schedules,
            ScheduleReminderJpaRepository reminders,
            PlatformTransactionManager transactionManager) {
        return new JpaScheduleRepository(schedules, reminders, new TransactionTemplate(transactionManager));
    }

    @Bean
    ScheduleCategoryRepository scheduleCategoryRepository(ScheduleCategoryJpaRepository categories) {
        return new JpaScheduleCategoryRepository(categories);
    }

    @Bean
    UserConsentRepository userConsentRepository(UserConsentJpaRepository userConsents) {
        return new JpaUserConsentRepository(userConsents);
    }

    @Bean
    AutomationSettingsRepository automationSettingsRepository(
            AutomationSettingsJpaRepository automationSettings,
            AutomationSourceOverrideJpaRepository sourceOverrides,
            PlatformTransactionManager transactionManager) {
        return new JpaAutomationSettingsRepository(
                automationSettings, sourceOverrides, new TransactionTemplate(transactionManager));
    }

    @Bean
    ScheduleProposalRepository scheduleProposalRepository(ScheduleProposalJpaRepository proposals) {
        return new JpaScheduleProposalRepository(proposals);
    }

    @Bean
    AssetRepository assetRepository(AssetJpaRepository assets) {
        return new JpaAssetRepository(assets);
    }

    @Bean
    IntegrationProviderRepository integrationProviderRepository(IntegrationProviderJpaRepository providers) {
        return new JpaIntegrationProviderRepository(providers);
    }

    /** {@link SecretCipher} 구현은 {@code infrastructure:security}가 준다. 여기서는 포트 타입만 안다. */
    @Bean
    IntegrationConnectionRepository integrationConnectionRepository(
            IntegrationConnectionJpaRepository connections, SecretCipher cipher) {
        return new JpaIntegrationConnectionRepository(connections, cipher);
    }

    @Bean
    IntegrationRoomRepository integrationRoomRepository(
            IntegrationRoomJpaRepository rooms, PlatformTransactionManager transactionManager) {
        return new JpaIntegrationRoomRepository(rooms, new TransactionTemplate(transactionManager));
    }

    /** 구독 비밀값도 연동 토큰과 같은 자산이다. 암호화는 저장소 경계에서만 일어난다. */
    @Bean
    MessageSubscriptionRepository messageSubscriptionRepository(
            MessageSubscriptionJpaRepository subscriptions, SecretCipher cipher) {
        return new JpaMessageSubscriptionRepository(subscriptions, cipher);
    }

    @Bean
    ReceivedMessageRepository receivedMessageRepository(ReceivedMessageJpaRepository messages) {
        return new JpaReceivedMessageRepository(messages);
    }
}
