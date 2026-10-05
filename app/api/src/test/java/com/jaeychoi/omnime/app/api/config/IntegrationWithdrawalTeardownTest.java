package com.jaeychoi.omnime.app.api.config;

import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.DISCORD;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.WEBEX;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.identity;
import static com.jaeychoi.omnime.domain.integration.IntegrationFixture.tokens;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.IntegrationFixture.InMemoryConnections;
import com.jaeychoi.omnime.domain.integration.IntegrationFixture.InMemoryMessageSubscriptions;
import com.jaeychoi.omnime.domain.integration.IntegrationFixture.InMemoryRooms;
import com.jaeychoi.omnime.domain.integration.IntegrationFixture.RecordingSubscriptionGateway;
import com.jaeychoi.omnime.domain.integration.IntegrationFixture.StubOAuth;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentity;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentityRepository;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLink;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccountRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.poll.InMemoryPolledRooms;
import com.jaeychoi.omnime.domain.integration.poll.PolledMessage;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;

/**
 * 탈퇴가 연동을 실제로 놓는지. <b>여기서 확인하는 것은 결과가 아니라 순서다</b> —— 이 정리에는
 * 트랜잭션이 없고 {@code WithdrawUser}가 실패를 삼키므로, 중간에서 죽었을 때 남는 상태가 무엇인지가
 * 곧 사용자에게 남는 피해다.
 */
class IntegrationWithdrawalTeardownTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-06T00:00:00Z");

    private InMemoryConnections connections;
    private InMemoryRooms rooms;
    private InMemoryPolledRooms polledRooms;
    private InMemoryMessageSubscriptions subscriptions;
    private StubOAuth oauth;
    private RecordingSubscriptionGateway webexGateway;
    private IntegrationConnection connection;
    private boolean unreachableOAuth;
    private final List<UUID> deletedCalendarAccountsOf = new java.util.ArrayList<>();

    @BeforeEach
    void setUp() {
        connections = new InMemoryConnections();
        rooms = new InMemoryRooms();
        polledRooms = new InMemoryPolledRooms();
        subscriptions = new InMemoryMessageSubscriptions();
        oauth = new StubOAuth();
        webexGateway = new RecordingSubscriptionGateway();
        connection = connections.save(IntegrationConnection.connect(
                USER_ID, IntegrationFixture.TEAM_ID, WEBEX, identity(), tokens("access-1", "refresh-1"), NOW));
        rooms.replaceAll(connection.id(), List.of(new IntegrationRoom("room-1", "팀 공지")));
        subscriptions.saveAll(List.of(MessageSubscription.create(connection.id(), "hook-1", "secret-1")));
    }

    private IntegrationWithdrawalTeardown teardown(IntegrationRoomRepository roomRepository) {
        return new IntegrationWithdrawalTeardown(
                connections,
                roomRepository,
                subscriptions,
                unreachableOAuth ? failingRevoke() : oauth,
                new NoCalendarSyncIdentities(),
                new NoCalendarSyncLinks(),
                calendarAccounts(),
                Map.of(webexGateway.providerKey(), webexGateway),
                polledRooms);
    }

    /** 지우라는 요청만 기록한다. 나머지는 탈퇴 정리가 부르지 않는다. */
    private CalendarAccountRepository calendarAccounts() {
        return new CalendarAccountRepository() {
            @Override
            public Optional<CalendarAccount> findByUserIdAndProviderKey(UUID userId, String providerKey) {
                return Optional.empty();
            }

            @Override
            public List<CalendarAccount> findDue(Instant syncedBefore, int limit) {
                return List.of();
            }

            @Override
            public boolean tryClaim(UUID id, Instant now, Instant until) {
                return false;
            }

            @Override
            public void release(UUID id) {}

            @Override
            public CalendarAccount save(CalendarAccount account) {
                return account;
            }

            @Override
            public Optional<CalendarAccount> markSynced(UUID id, Instant syncedAt) {
                return Optional.empty();
            }

            @Override
            public Optional<CalendarAccount> markNeedsReconnect(UUID id) {
                return Optional.empty();
            }

            @Override
            public Map<String, String> findSkippedEvents(UUID accountId) {
                return Map.of();
            }

            @Override
            public void replaceSkippedEvents(UUID accountId, Map<String, String> skipped) {}

            @Override
            public void deleteById(UUID id) {}

            @Override
            public void deleteAllByUserId(UUID userId) {
                deletedCalendarAccountsOf.add(userId);
            }
        };
    }

    /** 폐기에서 죽는 제공자. {@code StubOAuth}가 final이라 감싸지 않고 따로 세운다. */
    private IntegrationOAuthGateway failingRevoke() {
        return new IntegrationOAuthGateway() {
            @Override
            public URI authorizeUrl(String providerKey, String state) {
                throw new UnsupportedOperationException();
            }

            @Override
            public IntegrationTokens exchangeCode(String providerKey, String code) {
                throw new UnsupportedOperationException();
            }

            @Override
            public IntegrationTokens refresh(String providerKey, String refreshToken) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void revoke(String providerKey, String accessToken) {
                throw new IllegalStateException("제공자에 닿지 못했다");
            }
        };
    }

    @Test
    @DisplayName("탈퇴하면 연동이 재동의 상태로 내려가고 방·구독이 비고 토큰이 폐기된다")
    void tearsDownEverythingTheConnectionLeftRunning() {
        teardown(rooms).tearDown(USER_ID);

        assertThat(connections.saved.get(connection.id()).status())
                .isEqualTo(IntegrationConnectionStatus.NEEDS_RECONSENT);
        assertThat(rooms.byConnection.get(connection.id())).isEmpty();
        assertThat(subscriptions.saved).isEmpty();
        assertThat(oauth.revoked).containsExactly("access-1");
    }

    @Test
    @DisplayName("주기적으로 읽던 방의 읽기 상태를 지운다 —— 읽어 두고 아직 싣지 않은 글이 탈퇴 뒤에 선별로 넘어가지 않는다")
    void forgetsThePollingStateSoFetchedPostsAreNotScreenedAfterLeaving() {
        polledRooms.track(connection.id(), USER_ID, "naver-band", "room-1");
        polledRooms.outbox.put(
                UUID.randomUUID(),
                new PolledMessage(UUID.randomUUID(), connection.id(), "room-1", "p1#0", "내일 3시 상담", NOW, NOW));

        teardown(rooms).tearDown(USER_ID);

        assertThat(polledRooms.states).isEmpty();
        assertThat(polledRooms.outbox).isEmpty();
    }

    @Test
    @DisplayName("가져오기 계정을 지운다 —— 남으면 주기 워커가 탈퇴한 사람의 비밀번호로 네이버를 계속 부른다")
    void deletesCalendarImportAccounts() {
        teardown(rooms).tearDown(USER_ID);

        assertThat(deletedCalendarAccountsOf).containsExactly(USER_ID);
    }

    @Test
    @DisplayName("제공자에게 등록해 둔 웹훅을 지운다 —— 우리 행만 지우면 탈퇴한 사람의 대화가 계속 도착한다")
    void unsubscribesAtTheProvider() {
        teardown(rooms).tearDown(USER_ID);

        assertThat(webexGateway.unsubscribed).containsExactly("hook-1");
    }

    /**
     * 지우는 데 토큰이 필요하다. 폐기가 먼저 일어나면 제공자는 그 요청을 거절하고, 웹훅은 남는다.
     * 폐기에서 죽여 놓고 등록 해제가 이미 끝나 있는지를 본다 —— 순서가 뒤집히면 이 시험이 깨진다.
     */
    @Test
    @DisplayName("등록 해제는 토큰을 폐기하기 전에 한다")
    void unsubscribesBeforeRevokingTheToken() {
        unreachableOAuth = true;

        assertThatThrownBy(() -> teardown(rooms).tearDown(USER_ID)).isInstanceOf(IllegalStateException.class);

        assertThat(webexGateway.unsubscribed).containsExactly("hook-1");
    }

    /**
     * 예전에는 {@code save}가 마지막이었다. 방을 지우다 죽으면 연동이 {@code CONNECTED}로 남아
     * {@code TouchIntegrationConnections}가 탈퇴한 계정의 토큰을 계속 갱신했다.
     */
    @Test
    @DisplayName("정리 도중에 죽어도 연동은 이미 재동의 상태다")
    void throwsTheSwitchBeforeAnythingElseCanFail() {
        IntegrationRoomRepository exploding = new IntegrationRoomRepository() {
            @Override
            public List<IntegrationRoom> findAllByConnectionId(UUID connectionId) {
                return List.of();
            }

            @Override
            public void replaceAll(UUID connectionId, List<IntegrationRoom> selected) {
                throw new IllegalStateException("DB가 흔들렸다");
            }
        };

        assertThatThrownBy(() -> teardown(exploding).tearDown(USER_ID)).isInstanceOf(IllegalStateException.class);

        assertThat(connections.saved.get(connection.id()).status())
                .isEqualTo(IntegrationConnectionStatus.NEEDS_RECONSENT);
    }

    @Test
    @DisplayName("제공자에게 닿지 못해도 우리 쪽 정리는 끝까지 간다")
    void keepsGoingWhenTheProviderIsUnreachable() {
        webexGateway.failure = new IllegalStateException("제공자가 응답하지 않는다");

        teardown(rooms).tearDown(USER_ID);

        assertThat(subscriptions.saved).isEmpty();
        assertThat(rooms.byConnection.get(connection.id())).isEmpty();
        assertThat(oauth.revoked).containsExactly("access-1");
    }

    @Test
    @DisplayName("웹훅으로 받지 않는 제공자는 지울 등록이 없다")
    void skipsProvidersThatHaveNoSubscriptionGateway() {
        IntegrationConnection discord = connections.save(IntegrationConnection.connect(
                USER_ID, IntegrationFixture.TEAM_ID, DISCORD, identity(), tokens("access-2", "refresh-2"), NOW));
        subscriptions.saveAll(List.of(MessageSubscription.create(discord.id(), "hook-2", "secret-2")));

        teardown(rooms).tearDown(USER_ID);

        assertThat(webexGateway.unsubscribed).containsExactly("hook-1");
        assertThat(connections.saved.get(discord.id()).status()).isEqualTo(IntegrationConnectionStatus.NEEDS_RECONSENT);
        assertThat(subscriptions.saved).isEmpty();
    }

    private static final class NoCalendarSyncIdentities implements CalendarSyncIdentityRepository {

        @Override
        public Optional<CalendarSyncIdentity> findByUserId(UUID userId) {
            return Optional.empty();
        }

        @Override
        public CalendarSyncIdentity insertIfAbsent(CalendarSyncIdentity identity) {
            return identity;
        }

        @Override
        public void deleteByUserId(UUID userId) {}
    }

    private static final class NoCalendarSyncLinks implements CalendarSyncLinkRepository {

        @Override
        public List<CalendarSyncLink> findAllByUserIdAndProviderKey(UUID userId, String providerKey) {
            return List.of();
        }

        @Override
        public void upsertAll(Collection<CalendarSyncLink> links) {}

        @Override
        public void deleteAllByUserIdAndIdIn(UUID userId, Collection<UUID> ids) {}

        @Override
        public void deleteAllByUserIdAndProviderKey(UUID userId, String providerKey) {}

        @Override
        public void deleteAllByUserId(UUID userId) {}
    }
}
