package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentityRepository;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccountRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionGateway;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionRepository;
import com.jaeychoi.omnime.domain.integration.poll.PolledRoomRepository;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;
import com.jaeychoi.omnime.domain.user.account.WithdrawalTeardown;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 탈퇴하면 연동이 남긴 살아 있는 장치를 놓는다. {@code domain:user}는 {@code domain:integration}을
 * 알지 못하므로 엮는 일은 {@code app:api}가 한다.
 *
 * <p><b>연동 행 자체는 지우지 않는다.</b> {@code integration_connections}에는
 * {@code integration_received_messages}와 메신저에서 온 해석 요청({@code interpretation_jobs.source_connection_id})이
 * {@code ON DELETE CASCADE}로 매달려 있다. 행을 지우면 그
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
 *   <li>주기적으로 읽던 방(네이버 밴드)의 읽기 상태를 지운다 —— 이미 읽어 와 아직 싣지 않은 글이 탈퇴 뒤에
 *       선별로 넘어가지 않는다. 연동 행을 남기므로 외래 키가 대신 지워 주지 않는다
 * </ul>
 *
 * <p>암호화된 채로 남는 토큰 값은 폐기된 뒤라 열쇠로서는 죽어 있지만 그래도 남는다. 그것을 비우려면
 * 연동 행을 지울 수 있어야 하고, 그것은 위의 수신 메시지 보관 결정과 같은 결정이다.
 */
@Slf4j
@RequiredArgsConstructor
final class IntegrationWithdrawalTeardown implements WithdrawalTeardown {

    private final IntegrationConnectionRepository connections;
    private final IntegrationRoomRepository rooms;
    private final MessageSubscriptionRepository subscriptions;
    private final IntegrationOAuthGateway oauth;
    private final CalendarSyncIdentityRepository calendarSyncIdentities;
    private final CalendarSyncLinkRepository calendarSyncLinks;
    /** 네이버 예약 같은 가져오기 계정. 애플리케이션 비밀번호를 들고 있어 가장 먼저 지운다. */
    private final CalendarAccountRepository calendarAccounts;
    /** 제공자 키로 찾는다. 웹훅으로 받지 않는 제공자는 여기 없다. */
    private final Map<String, MessageSubscriptionGateway> subscriptionGateways;
    /** 주기적으로 읽는 방의 차례·지문·보내지 않은 글. */
    private final PolledRoomRepository polledRooms;

    @Override
    public void tearDown(UUID userId) {
        // 가져오기 계정은 연동 행과 달리 매달린 기록이 없어 행째 지운다. 주기 워커가 탈퇴한 사람의 자격으로
        // 네이버를 계속 부르는 것도 이것으로 멈춘다.
        // CALENDAR-TABLES-LEGACY: 탈퇴하면 옛 캘린더 표를 비운다 — A2에서 새 캘린더 표로 옮기고 B에서 지운다(calendar-tables-redesign-2026-10-26)
        calendarAccounts.deleteAllByUserId(userId);
        calendarSyncLinks.deleteAllByUserId(userId);
        calendarSyncIdentities.deleteByUserId(userId);
        connections.findAllByUserId(userId).forEach(this::revoke);
    }

    /**
     * <b>멈추는 스위치를 가장 먼저 내린다.</b> 이 유스케이스에는 트랜잭션이 없어서 쓰기 하나하나가
     * 따로 커밋되고, 게다가 {@code WithdrawUser}가 정리 실패를 잡아 로그만 남긴다 — 중간에서 죽으면
     * 탈퇴는 성공으로 끝나고 아무도 모른다. 그래서 <b>어디에서 죽든 남는 상태가 안전한 쪽</b>이 되도록
     * 순서를 정한다.
     *
     * <p>재동의 상태가 그 스위치다. {@code TouchIntegrationConnections}가 {@code CONNECTED}만 고르므로,
     * 이 한 줄이 탈퇴한 계정의 토큰을 제공자에게 계속 갱신시키던 바깥 호출을 멈춘다. 예전에는 이것이
     * <b>마지막</b>이었다 — 구독과 방을 지운 뒤 여기서 죽으면 연동은 {@code CONNECTED}로 남아 그 갱신이
     * 계속됐다. {@code WithdrawUser}가 표시를 먼저 쓰는 것과 같은 이유로 여기서도 먼저 쓴다.
     *
     * <p>그다음이 <b>제공자 쪽 등록 해제</b>다. 우리 행만 지우면 제공자는 계속 보낸다 — 방이 비어 있어
     * {@code ReceiveIntegrationMessage}가 버리므로 저장도 AI 호출도 없지만, <b>탈퇴한 사람의 대화가
     * 계속 우리 서버에 도착한다.</b> 지우는 데 토큰이 필요하므로 폐기보다 먼저 해야 한다.
     *
     * <p>제공자에게 닿지 못해도 우리 쪽 정리는 진행한다. 사용자는 이미 떠났고, 제공자가 응답하지
     * 않는다는 이유로 우리 행을 남겨 두는 것이 더 나쁘다 — {@code ReplaceIntegrationRooms}가 같은
     * 판단을 한다.
     */
    private void revoke(IntegrationConnection connection) {
        connections.save(connection.needingReconsent());

        List<MessageSubscription> registered = subscriptions.findAllByConnectionId(connection.id());
        unsubscribeAtProvider(connection, registered);
        subscriptions.deleteAll(registered);
        rooms.replaceAll(connection.id(), List.of());
        polledRooms.retainOnly(connection.id(), List.of());

        oauth.revoke(connection.providerKey(), connection.accessToken());
    }

    /**
     * 제공자에게 "이제 보내지 마라"고 말한다. 실패는 삼킨다 — 여기서 멈추면 나머지 정리가 통째로
     * 남고, 그쪽이 훨씬 나쁘다.
     */
    private void unsubscribeAtProvider(IntegrationConnection connection, List<MessageSubscription> registered) {
        if (registered.isEmpty()) {
            return;
        }
        MessageSubscriptionGateway gateway = subscriptionGateways.get(connection.providerKey());
        if (gateway == null) {
            // 웹훅으로 받지 않는 제공자다. Discord처럼 상시 연결로 받는 쪽에는 지울 등록이 없다.
            return;
        }
        try {
            gateway.unsubscribe(connection, registered);
        } catch (RuntimeException notUnsubscribed) {
            log.warn(
                    "withdrawal could not unsubscribe at provider: providerKey={} reason={}",
                    connection.providerKey(),
                    notUnsubscribed.toString());
        }
    }
}
