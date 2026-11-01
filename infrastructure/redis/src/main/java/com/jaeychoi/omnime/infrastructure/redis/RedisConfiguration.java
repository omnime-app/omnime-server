package com.jaeychoi.omnime.infrastructure.redis;

import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsRedisReadings;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshotLock;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshotStore;
import com.jaeychoi.omnime.domain.asset.AssetReadUrlCache;
import com.jaeychoi.omnime.domain.assistant.conversation.ConversationDrafts;
import com.jaeychoi.omnime.domain.integration.authorization.AuthorizationRequestStore;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokenTouchLock;
import com.jaeychoi.omnime.domain.integration.message.MessageScreeningQueue;
import com.jaeychoi.omnime.domain.integration.message.SeenMessageMemory;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundleBin;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipMemory;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventPublisher;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventSubscriber;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobQueue;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestLock;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveQueue;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimeAskLock;
import com.jaeychoi.omnime.domain.schedule.team.expiry.TeamScheduleRequestLock;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollLock;
import com.jaeychoi.omnime.domain.team.invite.InviteCodeAttempts;
import com.jaeychoi.omnime.domain.team.lifecycle.TeamLifecycleLock;
import com.jaeychoi.omnime.domain.user.auth.port.RefreshTokenStore;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

@Configuration
public class RedisConfiguration {

    @Bean
    AuthorizationRequestStore authorizationRequestStore(
            StringRedisTemplate redisTemplate, @Value("${integration.state-ttl}") Duration ttl) {
        return new RedisAuthorizationRequestStore(redisTemplate, ttl);
    }

    @Bean
    RefreshTokenStore refreshTokenStore(
            StringRedisTemplate redisTemplate, @Value("${security.jwt.refresh-token-ttl}") Duration ttl) {
        return new RedisRefreshTokenStore(redisTemplate, ttl, Clock.systemUTC());
    }

    /**
     * 캐시 수명은 주소의 남은 수명에서 이 여유분을 뺀 값이다 — 어댑터가 뺀다. 수명을 두 값으로 받으면
     * 거꾸로 적을 수 있고, 캐시가 주소보다 오래 살면 거의 죽은 주소를 나눠 주게 된다.
     */
    @Bean
    AssetReadUrlCache assetReadUrlCache(
            StringRedisTemplate redisTemplate, @Value("${storage.read-url-cache-margin}") Duration margin) {
        return new RedisAssetReadUrlCache(redisTemplate, margin, Clock.systemUTC());
    }

    /**
     * 토큰 미리 갈아 끼우기 한 회차를 한 대만 돌게 한다. 수명이 분 단위인 값이라 TTL이 곧 정책인
     * 여기에 둔다 — 만료된 잠금을 훑어 지우는 청소 코드가 필요 없다.
     */
    @Bean
    IntegrationTokenTouchLock integrationTokenTouchLock(StringRedisTemplate redisTemplate) {
        return new RedisIntegrationTokenTouchLock(redisTemplate);
    }

    /** 탈퇴 계정 정리 한 회차를 한 대만 돌게 한다. 토큰 갈아 끼우기 잠금과 같은 이유로 여기 둔다. */
    @Bean
    com.jaeychoi.omnime.domain.user.account.WithdrawnUserCleanupLock withdrawnUserCleanupLock(
            StringRedisTemplate redisTemplate) {
        return new RedisWithdrawnUserCleanupLock(redisTemplate);
    }

    /** 모임 수명 작업 한 회차를 한 대만 돌게 한다. 탈퇴 계정 정리 잠금과 같은 이유로 여기 둔다. */
    @Bean
    TeamLifecycleLock teamLifecycleLock(StringRedisTemplate redisTemplate) {
        return new RedisTeamLifecycleLock(redisTemplate);
    }

    /** 연동 해제 작업 한 회차를 한 대만 돌게 한다. 모임 수명 작업 잠금과 같은 이유로 여기 둔다. */
    @Bean
    com.jaeychoi.omnime.domain.integration.connection.IntegrationDisconnectLock integrationDisconnectLock(
            StringRedisTemplate redisTemplate) {
        return new RedisIntegrationDisconnectLock(redisTemplate);
    }

    /** 모임 일정 응답을 닫는 정기 작업 한 회차를 한 대만 돌게 한다. 모임 수명 작업 잠금과 같은 이유로 여기 둔다. */
    @Bean
    TeamScheduleRequestLock teamScheduleRequestLock(StringRedisTemplate redisTemplate) {
        return new RedisTeamScheduleRequestLock(redisTemplate);
    }

    /** 시간 투표 정기 작업 한 회차를 한 대만 돌게 한다. 모임 수명 작업 잠금과 같은 이유로 여기 둔다. */
    @Bean
    TeamTimePollLock teamTimePollLock(StringRedisTemplate redisTemplate) {
        return new RedisTeamTimePollLock(redisTemplate);
    }

    /** 근무표 신청 받기 정기 작업 한 회차를 한 대만 돌게 한다. 모임 수명 작업 잠금과 같은 이유로 여기 둔다. */
    @Bean
    RosterRequestLock rosterRequestLock(StringRedisTemplate redisTemplate) {
        return new RedisRosterRequestLock(redisTemplate);
    }

    /** 근무 종료 알림 정기 작업 한 회차를 한 대만 돌게 한다. 다른 정기 작업 잠금과 같은 이유로 여기 둔다. */
    @Bean
    ShiftOvertimeAskLock shiftOvertimeAskLock(StringRedisTemplate redisTemplate) {
        return new RedisShiftOvertimeAskLock(redisTemplate);
    }

    /**
     * 틀린 초대 코드 세기. 창이 곧 정책이라(10분) 관계형 테이블이 아니라 여기 둔다 — 지나간 시도를 쌓아 둘 까닭이 없고 청소 코드도
     * 필요 없다.
     */
    @Bean
    InviteCodeAttempts inviteCodeAttempts(
            StringRedisTemplate redisTemplate,
            @Value("${team.invite.code-attempts.max-failures}") int maxFailures,
            @Value("${team.invite.code-attempts.window}") Duration window) {
        return new RedisInviteCodeAttempts(redisTemplate, maxFailures, window);
    }

    @Bean
    InterpretationJobQueue interpretationJobQueue(StringRedisTemplate redisTemplate) {
        return new RedisInterpretationJobQueue(redisTemplate);
    }

    /** 근무표 계산 대기열 — 계산 id만. 해석 잡과 열쇠를 나눈다(풀이기는 따로 자리를 잡는다). */
    @Bean
    RosterSolveQueue rosterSolveQueue(StringRedisTemplate redisTemplate) {
        return new RedisRosterSolveQueue(redisTemplate);
    }

    /**
     * 이미 받은 메시지의 기억. 수명이 곧 정책이라(하루) 관계형 테이블이 아니라 여기 둔다 — 남의 대화의
     * 좌표를 DB에 쌓지 않고, 청소 코드도 필요 없다.
     */
    @Bean
    SeenMessageMemory seenMessageMemory(
            StringRedisTemplate redisTemplate, @Value("${integration.receive.seen-retention}") Duration retention) {
        return new RedisSeenMessageMemory(redisTemplate, retention);
    }

    /** 받는 사람이 지금도 그 방에 있는지의 답. 수명(10분)이 곧 방을 나간 사람에게 더 갈 수 있는 최대 시간이다. */
    @Bean
    RoomMembershipMemory roomMembershipMemory(
            StringRedisTemplate redisTemplate, @Value("${integration.receive.membership-cache}") Duration retention) {
        return new RedisRoomMembershipMemory(redisTemplate, retention);
    }

    /**
     * 방 묶음 통. 아직 누구 몫으로도 저장하지 않은 남의 대화를 방이 조용해질 때까지 들고 있다 — 선별 대기열과 같은 자리이고, 글은
     * 잠가서 든다. 수명은 규칙({@code integration.bundle})이 부를 때마다 넘긴다.
     */
    @Bean
    RoomBundleBin roomBundleBin(StringRedisTemplate redisTemplate, ObjectMapper objectMapper, DataCipher cipher) {
        return new RedisRoomBundleBin(redisTemplate, objectMapper, cipher);
    }

    /**
     * 대화 초안(Omni 근무표 만들기 세션, 2026-10-31). 수명(24시간)이 곧 정책이라 관계형 테이블이 아니라 여기 둔다 — 지나간 세션을 쌓아 둘 까닭이
     * 없고 청소 코드도 필요 없다. 모임 멤버 이름이 들어 있어 잠가서 든다. 수명은 부르는 쪽이 쓸 때마다 넘긴다.
     */
    @Bean
    ConversationDrafts conversationDrafts(
            StringRedisTemplate redisTemplate, ObjectMapper objectMapper, DataCipher cipher) {
        return new RedisConversationDrafts(redisTemplate, objectMapper, cipher);
    }

    @Bean
    MessageScreeningQueue messageScreeningQueue(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        return new RedisMessageScreeningQueue(redisTemplate, objectMapper);
    }

    /**
     * 사건이 프로세스 안에서 곧바로 전달되지 않고 Redis를 지나간다. 지금은 발행하는 워커와 구독하는
     * API가 같은 프로세스지만, 이렇게 두어야 워커를 떼어낼 때 이 배선이 바뀌지 않는다.
     */
    @Bean
    InterpretationEventPublisher interpretationEventPublisher(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            @Value("${interpretation.events.channel}") String channel) {
        return new RedisInterpretationEventPublisher(redisTemplate, objectMapper, channel);
    }

    @Bean
    InterpretationEventSubscriber interpretationEventSubscriber(
            RedisMessageListenerContainer listeners,
            ObjectMapper objectMapper,
            @Value("${interpretation.events.channel}") String channel) {
        return new RedisInterpretationEventSubscriber(listeners, objectMapper, channel);
    }

    /**
     * 운영 상태판의 Redis 값(관리 콘솔 개편 5-1). 싼 명령만 쓴다 — 무엇을 부르는지는 {@link RedisOpsReadings}. 오래 집힌 묶음의 기준은 묶음을 이어받는
     * 기준({@code integration.bundle.claim-lease})과 같다.
     */
    @Bean
    OpsRedisReadings opsRedisReadings(
            StringRedisTemplate redisTemplate,
            @Value("${interpretation.events.channel}") String channel,
            @Value("${integration.bundle.claim-lease}") Duration claimLease) {
        return new RedisOpsReadings(redisTemplate, channel, claimLease);
    }

    /** 마지막 스냅샷 한 장. 수명이 곧 "수집기가 살아 있나"의 답이라 여기 둔다. */
    @Bean
    OpsSnapshotStore opsSnapshotStore(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            @Value("${admin.ops-snapshot.latest-ttl}") Duration ttl) {
        return new RedisOpsSnapshotStore(redisTemplate, objectMapper, ttl);
    }

    /** 수집 한 회차를 한 대만 돌게 한다. 다른 정기 작업 잠금과 같은 이유로 여기 둔다. */
    @Bean
    OpsSnapshotLock opsSnapshotLock(StringRedisTemplate redisTemplate) {
        return new RedisOpsSnapshotLock(redisTemplate);
    }

    @Bean(destroyMethod = "destroy")
    RedisMessageListenerContainer redisMessageListenerContainer(RedisConnectionFactory connectionFactory) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        return container;
    }
}
