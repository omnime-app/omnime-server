package com.jaeychoi.omnime.infrastructure.persistence.user;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettingsRepository;
import com.jaeychoi.omnime.domain.user.consent.UserConsentRepository;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsRepository;

/** {@code domain:user}가 선언한 포트의 JPA 어댑터를 배선한다. 어댑터 타입은 이 패키지 밖으로 나가지 않는다. */
@Configuration
class UserPersistenceConfiguration {

    @Bean
    UserRepository userRepository(
            UserJpaRepository users,
            SocialIdentityJpaRepository identities,
            PlatformTransactionManager transactionManager) {
        return new JpaUserRepository(users, identities, new TransactionTemplate(transactionManager));
    }

    @Bean
    UserConsentRepository userConsentRepository(UserConsentJpaRepository userConsents) {
        return new JpaUserConsentRepository(userConsents);
    }

    @Bean
    NotificationSettingsRepository notificationSettingsRepository(
            NotificationSettingsJpaRepository notificationSettings) {
        return new JpaNotificationSettingsRepository(notificationSettings);
    }

    @Bean
    AutomationSettingsRepository automationSettingsRepository(
            AutomationSettingsJpaRepository automationSettings,
            AutomationSourceOverrideJpaRepository sourceOverrides,
            AutomationConnectionOverrideJpaRepository connectionOverrides,
            PlatformTransactionManager transactionManager) {
        return new JpaAutomationSettingsRepository(
                automationSettings, sourceOverrides, connectionOverrides, new TransactionTemplate(transactionManager));
    }
}
