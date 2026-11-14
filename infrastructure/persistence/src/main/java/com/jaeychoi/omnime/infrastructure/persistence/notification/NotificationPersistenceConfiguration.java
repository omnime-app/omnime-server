package com.jaeychoi.omnime.infrastructure.persistence.notification;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;
import com.jaeychoi.omnime.domain.notification.PushDeliveryLedger;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/** {@code domain:notification}이 선언한 포트의 어댑터를 배선한다. 어댑터 타입은 이 패키지 밖으로 나가지 않는다. */
@Configuration
class NotificationPersistenceConfiguration {

    @Bean
    DeviceTokenRepository deviceTokenRepository(
            PushDeviceTokenJpaRepository deviceTokens, PlatformTransactionManager transactionManager) {
        return new JpaDeviceTokenRepository(deviceTokens, new TransactionTemplate(transactionManager));
    }

    @Bean
    PushDeliveryLedger pushDeliveryLedger(JdbcTemplate jdbc, DataCipher dataCipher, ObjectMapper json) {
        return new JdbcPushDeliveryLedger(jdbc, dataCipher, json);
    }
}
