package com.jaeychoi.omnime.infrastructure.persistence.integration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentityRepository;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.domain.integration.calendar.disconnect.CalendarSyncStateRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessageRepository;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionRepository;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/** {@code domain:integration}이 선언한 포트의 JPA 어댑터를 배선한다. */
@Configuration
class IntegrationPersistenceConfiguration {

    @Bean
    IntegrationProviderRepository integrationProviderRepository(IntegrationProviderJpaRepository providers) {
        return new JpaIntegrationProviderRepository(providers);
    }

    /**
     * 토큰을 잠그는 일은 엔티티의 {@code @Convert}가 한다 — 예전에는 어댑터가 cipher를 받아 들고
     * 다녔고, 그러면 <b>빠뜨려도 컴파일이 된다.</b> 지금은 타입이 안 맞아 컴파일이 안 된다.
     */
    @Bean
    IntegrationConnectionRepository integrationConnectionRepository(IntegrationConnectionJpaRepository connections) {
        return new JpaIntegrationConnectionRepository(connections);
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
    CalendarSyncStateRepository calendarSyncStateRepository(NamedParameterJdbcTemplate jdbc) {
        return new JdbcCalendarSyncStateRepository(jdbc);
    }

    @Bean
    IntegrationRoomRepository integrationRoomRepository(
            IntegrationRoomJpaRepository rooms, PlatformTransactionManager transactionManager) {
        return new JpaIntegrationRoomRepository(rooms, new TransactionTemplate(transactionManager));
    }

    /** 구독 비밀값도 연동 토큰과 같은 자산이다. 암호화는 저장소 경계에서만 일어난다. */
    @Bean
    MessageSubscriptionRepository messageSubscriptionRepository(MessageSubscriptionJpaRepository subscriptions) {
        return new JpaMessageSubscriptionRepository(subscriptions);
    }

    /**
     * 주기적으로 읽는 방의 차례·지문과 보낼 상자는 한 어댑터다({@code PolledRoomRepository}·{@code
     * PolledMessageOutbox}). 읽은 결과를 셋에 한 트랜잭션으로 적어야 한다.
     */
    @Bean
    JdbcPolledRooms polledRooms(
            NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactionManager, DataCipher cipher) {
        return new JdbcPolledRooms(jdbc, new TransactionTemplate(transactionManager), cipher);
    }

    @Bean
    ReceivedMessageRepository receivedMessageRepository(ReceivedMessageJpaRepository messages) {
        return new JpaReceivedMessageRepository(messages);
    }
}
