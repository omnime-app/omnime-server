package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentityRepository;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.message.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.MessageSubscriptionRepository;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;
import com.jaeychoi.omnime.domain.user.account.WithdrawalTeardown;

import lombok.RequiredArgsConstructor;

/**
 * 탈퇴하면 연동이 남긴 살아 있는 장치를 놓는다. {@code domain:user}는 {@code domain:integration}을
 * 알지 못하므로 엮는 일은 {@code app:api}가 한다.
 *
 * <p><b>연동 행 자체는 지우지 않는다.</b> {@code integration_connections}에는
 * {@code integration_received_messages}가 {@code ON DELETE CASCADE}로 매달려 있고, 거기에 다시
 * {@code interpretation_jobs.source_message_id}가 같은 규칙으로 매달려 있다. 행을 지우면 그
 * 사용자가 남긴 해석 기록이 함께 사라지는데, 탈퇴를 삭제가 아니라 표시로 바꾼 이유가 바로 그
 * 기록을 남기는 것이었다. <b>기록을 지키려면 연동 행을 남기는 수밖에 없고, 대신 그 행이 아무것도
 * 일으키지 못하게 만든다.</b>
 *
 * <p>그래서 세 가지를 한다.
 *
 * <ul>
 *   <li>제공자 쪽 토큰을 폐기한다 —— 우리가 들고 있는 문자열이 남의 계정을 대신하지 못하게 된다
 *   <li>재동의 상태로 내린다 —— {@code TouchIntegrationConnections}가 고르는 조건이
 *       {@code status = CONNECTED}라, 이것 하나가 탈퇴한 계정의 OAuth 토큰을 제공자에게 계속
 *       갱신시키던 <b>바깥으로 나가는 반복 호출</b>을 멈춘다
 *   <li>고른 방과 구독을 지운다 —— 웹훅이 몇 달 뒤에 들어와도
 *       {@code ReceiveIntegrationMessage}가 "고른 방이 아니다"로 버린다. 잡도, 해석도, 푸시도
 *       시작되지 않는다
 * </ul>
 *
 * <p>암호화된 채로 남는 토큰 값은 폐기된 뒤라 열쇠로서는 죽어 있지만 그래도 남는다. 그것을 비우려면
 * 연동 행을 지울 수 있어야 하고, 그것은 위의 수신 메시지 보관 결정과 같은 결정이다.
 */
@RequiredArgsConstructor
final class IntegrationWithdrawalTeardown implements WithdrawalTeardown {

    private final IntegrationConnectionRepository connections;
    private final IntegrationRoomRepository rooms;
    private final MessageSubscriptionRepository subscriptions;
    private final IntegrationOAuthGateway oauth;
    private final CalendarSyncIdentityRepository calendarSyncIdentities;
    private final CalendarSyncLinkRepository calendarSyncLinks;

    @Override
    public void tearDown(UUID userId) {
        calendarSyncLinks.deleteAllByUserId(userId);
        calendarSyncIdentities.deleteByUserId(userId);
        connections.findAllByUserId(userId).forEach(this::revoke);
    }

    /**
     * 우리 쪽 상태를 먼저 확정하고 제공자를 부른다. 폐기는 실패해도 예외를 올리지 않기로 되어
     * 있지만({@link IntegrationOAuthGateway#revoke}), 그 약속에 우리 행의 상태를 걸어 둘 이유는 없다.
     */
    private void revoke(IntegrationConnection connection) {
        List<MessageSubscription> registered = subscriptions.findAllByConnectionId(connection.id());
        subscriptions.deleteAll(registered);
        rooms.replaceAll(connection.id(), List.of());
        connections.save(connection.needingReconsent());
        oauth.revoke(connection.providerKey(), connection.accessToken());
    }
}
