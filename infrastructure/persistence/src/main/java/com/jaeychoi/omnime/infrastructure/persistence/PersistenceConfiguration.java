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
import com.jaeychoi.omnime.domain.integration.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.integration.IntegrationRoomRepository;
import com.jaeychoi.omnime.domain.integration.SecretCipher;
import com.jaeychoi.omnime.domain.interpretation.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.notice.NoticeRepository;
import com.jaeychoi.omnime.domain.policy.PolicyRepository;
import com.jaeychoi.omnime.domain.schedule.ScheduleRepository;
import com.jaeychoi.omnime.domain.user.AutomationSettingsRepository;
import com.jaeychoi.omnime.domain.user.NotificationSettingsRepository;
import com.jaeychoi.omnime.domain.user.UserConsentRepository;
import com.jaeychoi.omnime.domain.user.UserRepository;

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
}
