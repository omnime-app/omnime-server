package com.jaeychoi.omnime.infrastructure.persistence.billing;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.billing.grant.EntitlementGrantRepository;
import com.jaeychoi.omnime.domain.billing.notification.StoreNotificationLog;
import com.jaeychoi.omnime.domain.billing.notification.SubscriptionStateRepository;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchaseRepository;

/** {@code domain:billing}이 선언한 포트의 어댑터를 배선한다. */
@Configuration
class BillingPersistenceConfiguration {

    @Bean
    StorePurchaseRepository storePurchaseRepository(JdbcTemplate jdbc) {
        return new JdbcStorePurchaseRepository(jdbc);
    }

    @Bean
    SubscriptionStateRepository subscriptionStateRepository(JdbcTemplate jdbc) {
        return new JdbcSubscriptionStateRepository(jdbc);
    }

    @Bean
    StoreNotificationLog storeNotificationLog(JdbcTemplate jdbc) {
        return new JdbcStoreNotificationLog(jdbc);
    }

    @Bean
    EntitlementGrantRepository entitlementGrantRepository(JdbcTemplate jdbc) {
        return new JdbcEntitlementGrantRepository(jdbc);
    }
}
