package com.jaeychoi.omnime.infrastructure.persistence.user;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.account.WithdrawnUserAnonymizer;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettingsRepository;
import com.jaeychoi.omnime.domain.user.consent.UserConsentRepository;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsRepository;
import com.jaeychoi.omnime.domain.user.suspension.UserSuspensions;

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

    /** 여러 모듈의 표를 한 트랜잭션에서 고친다. 표마다 엔티티를 거치면 계정 하나를 여러 커밋에 나눠 지우게 된다. */
    @Bean
    WithdrawnUserAnonymizer withdrawnUserAnonymizer(JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        return new JdbcWithdrawnUserAnonymizer(jdbc, new TransactionTemplate(transactionManager));
    }

    @Bean
    com.jaeychoi.omnime.domain.user.account.WithdrawnUserPurger withdrawnUserPurger(JdbcTemplate jdbc) {
        return new JdbcWithdrawnUserPurger(jdbc);
    }

    @Bean
    UserSuspensions userSuspensions(NamedParameterJdbcTemplate jdbc) {
        return new JdbcUserSuspensions(jdbc);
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
            PlatformTransactionManager transactionManager) {
        return new JpaAutomationSettingsRepository(
                automationSettings, sourceOverrides, new TransactionTemplate(transactionManager));
    }
}
