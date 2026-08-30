package com.jaeychoi.omnime.infrastructure.persistence.integration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentityRepository;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;
import com.jaeychoi.omnime.domain.integration.message.MessageSubscriptionRepository;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessageRepository;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;

/** {@code domain:integration}이 선언한 포트의 JPA 어댑터를 배선한다. */
@Configuration
class IntegrationPersistenceConfiguration {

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

    /** 저장이 유니크 키로 충돌을 판정하는 네이티브 upsert라 트랜잭션을 명시해야 한다. */
    @Bean
    CalendarSyncLinkRepository calendarSyncLinkRepository(
            CalendarSyncLinkJpaRepository links, PlatformTransactionManager transactionManager) {
        return new JpaCalendarSyncLinkRepository(links, new TransactionTemplate(transactionManager));
    }

    /** 첫 발급이 겹쳤을 때 넣기와 되읽기가 한 트랜잭션이어야 진 쪽이 이긴 값을 읽어 간다. */
    @Bean
    CalendarSyncIdentityRepository calendarSyncIdentityRepository(
            CalendarSyncIdentityJpaRepository identities, PlatformTransactionManager transactionManager) {
        return new JpaCalendarSyncIdentityRepository(identities, new TransactionTemplate(transactionManager));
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
