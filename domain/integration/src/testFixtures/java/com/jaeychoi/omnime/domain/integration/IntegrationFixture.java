package com.jaeychoi.omnime.domain.integration;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.jaeychoi.omnime.domain.integration.authorization.AuthorizationRequest;
import com.jaeychoi.omnime.domain.integration.authorization.AuthorizationRequestStore;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationDisconnectReason;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationInstallation;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessage;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessageRepository;
import com.jaeychoi.omnime.domain.integration.message.RoomMessageKey;
import com.jaeychoi.omnime.domain.integration.message.SeenMessageMemory;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMemberKey;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipGateway;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipMemory;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipUnavailableException;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscription;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionGateway;
import com.jaeychoi.omnime.domain.integration.message.subscription.MessageSubscriptionRepository;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomLookup;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;
import com.jaeychoi.omnime.domain.integration.team.InMemoryIntegrationTeams;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeamStatus;

/** 연동 유스케이스가 쓰는 포트들의 인메모리 대역. 목 프레임워크 대신 작은 구현으로 둔다. */
public final class IntegrationFixture {

    public static final String WEBEX = "webex";
    public static final String DISCORD = "discord";

    /** 연동이 붙는 모임. 모임을 따지지 않는 시험은 모두 이 모임에 붙인다. */
    public static final UUID TEAM_ID = UUID.fromString("0193c000-0000-7000-8000-00000000a7e0");

    private IntegrationFixture() {}

    public static IntegrationTokens tokens(String access, String refresh) {
        return new IntegrationTokens(access, refresh, Duration.ofDays(14), Duration.ofDays(90));
    }

    /** 설치 대상을 토큰 응답에 실어 주는 제공자(Discord). 그 값이 연동을 특정한다. */
    public static IntegrationTokens tokensInstalledInto(String access, String installationId, String installationName) {
        return new IntegrationTokens(
                access,
                "refresh-1",
                Duration.ofDays(14),
                Duration.ofDays(90),
                new IntegrationInstallation(installationId, installationName));
    }

    /** {@link #TEAM_ID}의 모임장이 {@code ownerId}인 진행 중인 모임 하나. */
    public static InMemoryIntegrationTeams teamOwnedBy(UUID ownerId) {
        InMemoryIntegrationTeams teams = new InMemoryIntegrationTeams();
        teams.add(TEAM_ID, ownerId, IntegrationTeamStatus.ACTIVE);
        return teams;
    }

    /** 해제 요청이 적힌 사본. */
    public static IntegrationConnection disconnectRequested(
            IntegrationConnection connection, IntegrationDisconnectReason reason, Instant at) {
        return new IntegrationConnection(
                connection.id(),
                connection.userId(),
                connection.teamId(),
                connection.providerKey(),
                connection.externalAccountId(),
                connection.email(),
                connection.accountLabel(),
                connection.status(),
                connection.accessToken(),
                connection.refreshToken(),
                connection.accessTokenExpiresAt(),
                connection.refreshTokenExpiresAt(),
                connection.connectedAt(),
                connection.automationMode(),
                at,
                reason);
    }

    public static IntegrationIdentity identity() {
        return new IntegrationIdentity("webex-user-1", "a@example.com", null);
    }

    public static final class InMemoryProviders implements IntegrationProviderRepository {

        private final Map<String, IntegrationProvider> byKey = new LinkedHashMap<>();

        public InMemoryProviders() {
            add(new IntegrationProvider(WEBEX, IntegrationProviderKind.MESSENGER, "Webex", null, true, null, null, 0));
            add(new IntegrationProvider(
                    "slack",
                    IntegrationProviderKind.MESSENGER,
                    "Slack",
                    URI.create("https://example.com/slack.png"),
                    false,
                    null,
                    null,
                    1));
            add(new IntegrationProvider(
                    DISCORD, IntegrationProviderKind.MESSENGER, "Discord", null, true, null, null, 2));
        }

        void add(IntegrationProvider provider) {
            byKey.put(provider.key(), provider);
        }

        @Override
        public List<IntegrationProvider> findAllByKind(IntegrationProviderKind kind) {
            return byKey.values().stream()
                    .filter(provider -> provider.kind() == kind)
                    .toList();
        }

        @Override
        public Optional<IntegrationProvider> findByKey(String key) {
            return Optional.ofNullable(byKey.get(key));
        }
    }

    public static final class InMemoryAuthorizationRequests implements AuthorizationRequestStore {

        public final Map<String, AuthorizationRequest> saved = new HashMap<>();

        @Override
        public void save(AuthorizationRequest request) {
            saved.put(request.state(), request);
        }

        /** 꺼내면서 지운다. 두 번째 호출은 빈 값이다. */
        @Override
        public Optional<AuthorizationRequest> consume(String state) {
            return Optional.ofNullable(saved.remove(state));
        }
    }

    /**
     * 방을 고른 연동을 찾으려면 고른 방을 알아야 한다. 같은 방 대역을 나눠 쓰려는 테스트는 그것을 넘기고,
     * 방을 보지 않는 테스트는 빈 것을 쓴다.
     */
    public static final class InMemoryConnections implements IntegrationConnectionRepository {

        public final Map<UUID, IntegrationConnection> saved = new LinkedHashMap<>();
        private final InMemoryRooms rooms;

        public InMemoryConnections() {
            this(new InMemoryRooms());
        }

        public InMemoryConnections(InMemoryRooms rooms) {
            this.rooms = rooms;
        }

        /** 진행 중이 아닌 모임(삭제 대기·끝남·없어짐). 받는 연동 조건이 teams와 조인하는 것을 흉내 낸다. */
        public final Set<UUID> inactiveTeams = new HashSet<>();

        @Override
        public List<IntegrationConnection> findAllByUserId(UUID userId) {
            return saved.values().stream()
                    .filter(connection -> connection.userId().equals(userId))
                    .toList();
        }

        @Override
        public int countLiveByUserId(UUID userId) {
            return (int) saved.values().stream()
                    .filter(connection -> connection.userId().equals(userId) && !connection.disconnectRequested())
                    .count();
        }

        @Override
        public List<IntegrationConnection> findLiveByTeamId(UUID teamId) {
            return saved.values().stream()
                    .filter(connection -> teamId.equals(connection.teamId()) && !connection.disconnectRequested())
                    .sorted(Comparator.comparing(IntegrationConnection::connectedAt))
                    .toList();
        }

        @Override
        public Optional<IntegrationConnection> findLiveByIdAndTeamId(UUID id, UUID teamId) {
            return Optional.ofNullable(saved.get(id))
                    .filter(connection -> teamId.equals(connection.teamId()) && !connection.disconnectRequested());
        }

        @Override
        public Optional<IntegrationConnection> findById(UUID id) {
            return Optional.ofNullable(saved.get(id));
        }

        @Override
        public Optional<IntegrationConnection> findLiveByTeamIdAndProviderKeyAndExternalAccountId(
                UUID teamId, String providerKey, String externalAccountId) {
            return saved.values().stream()
                    .filter(connection -> teamId.equals(connection.teamId())
                            && !connection.disconnectRequested()
                            && connection.providerKey().equals(providerKey)
                            && connection.externalAccountId().equals(externalAccountId))
                    .findFirst();
        }

        @Override
        public List<UUID> requestDisconnectByTeamId(UUID teamId, IntegrationDisconnectReason reason, Instant at) {
            List<UUID> requested = new ArrayList<>();
            for (IntegrationConnection connection : List.copyOf(saved.values())) {
                if (teamId.equals(connection.teamId()) && !connection.disconnectRequested()) {
                    saved.put(connection.id(), disconnectRequested(connection, reason, at));
                    requested.add(connection.id());
                }
            }
            return requested;
        }

        @Override
        public List<IntegrationConnection> findDisconnectRequested(int limit) {
            return saved.values().stream()
                    .filter(IntegrationConnection::disconnectRequested)
                    .sorted(Comparator.comparing(IntegrationConnection::disconnectRequestedAt))
                    .limit(limit)
                    .toList();
        }

        /** JPA 어댑터와 같이 받는 연동만 — 해제 요청이 없고 모임이 진행 중인 것. */
        @Override
        public List<IntegrationConnection> findAllSelectingRoom(String providerKey, String externalRoomId) {
            return saved.values().stream()
                    .filter(connection -> connection.providerKey().equals(providerKey))
                    .filter(connection -> !connection.disconnectRequested())
                    .filter(connection -> !inactiveTeams.contains(connection.teamId()))
                    .filter(connection -> rooms.findAllByConnectionId(connection.id()).stream()
                            .anyMatch(room -> room.externalId().equals(externalRoomId)))
                    .sorted(Comparator.comparing(IntegrationConnection::connectedAt))
                    .toList();
        }

        /**
         * JPA 어댑터와 같은 규칙으로 좁힌다 — 저장된 상태가 {@code CONNECTED}이고, 만료 시각이 있고
         * {@code threshold} 이하인 것만, 만료가 이른 순으로 {@code limit}개까지.
         *
         * <p>여기가 저쪽과 어긋나면 테스트가 거짓말을 한다. SQL에서 {@code NULL <= ?}가 참이 아닌 것을
         * 이 대역에서는 {@code null} 검사로 직접 써야 한다.
         */
        @Override
        public List<IntegrationConnection> findConnectedExpiringBefore(Instant threshold, int limit) {
            return saved.values().stream()
                    .filter(connection -> connection.status() == IntegrationConnectionStatus.CONNECTED)
                    .filter(connection -> connection.accessTokenExpiresAt() != null)
                    .filter(connection -> !connection.accessTokenExpiresAt().isAfter(threshold))
                    .sorted(Comparator.comparing(IntegrationConnection::accessTokenExpiresAt))
                    .limit(limit)
                    .toList();
        }

        @Override
        public IntegrationConnection save(IntegrationConnection connection) {
            saved.put(connection.id(), connection);
            return connection;
        }

        @Override
        public void deleteById(UUID id) {
            saved.remove(id);
        }
    }

    public static final class InMemoryRooms implements IntegrationRoomRepository {

        public final Map<UUID, List<IntegrationRoom>> byConnection = new LinkedHashMap<>();

        @Override
        public List<IntegrationRoom> findAllByConnectionId(UUID connectionId) {
            return byConnection.getOrDefault(connectionId, List.of());
        }

        @Override
        public void replaceAll(UUID connectionId, List<IntegrationRoom> selected) {
            byConnection.put(connectionId, List.copyOf(selected));
        }
    }

    /**
     * 제공자가 지금 돌려주는 방. 테스트가 {@code rooms}를 바꿔 방이 사라지거나 이름이 바뀐 상황을 만든다.
     *
     * <p>마지막으로 받은 연동을 {@code asked}에 남긴다. 어느 연동인지가 제공자에게 닿아야 목록을 그
     * 연동이 가리키는 공간으로 좁힐 수 있다.
     */
    public static final class StubRoomLookup implements IntegrationRoomLookup {

        public List<IntegrationRoom> rooms = List.of();
        public RuntimeException failure;
        public IntegrationConnection asked;

        @Override
        public List<IntegrationRoom> lookup(IntegrationConnection connection) {
            asked = connection;
            if (failure != null) {
                throw failure;
            }
            return rooms;
        }
    }

    /** 기본은 성공이다. 실패를 보고 싶은 테스트가 {@code failure}를 채운다. */
    public static final class StubOAuth implements IntegrationOAuthGateway {

        public final List<String> revoked = new ArrayList<>();
        public IntegrationTokens exchanged = tokens("access-1", "refresh-1");
        public IntegrationTokens refreshed = tokens("access-2", "refresh-2");
        public RuntimeException refreshFailure;

        @Override
        public URI authorizeUrl(String providerKey, String state) {
            return URI.create("https://example.com/authorize?state=" + state);
        }

        @Override
        public IntegrationTokens exchangeCode(String providerKey, String code) {
            return exchanged;
        }

        @Override
        public IntegrationTokens refresh(String providerKey, String refreshToken) {
            if (refreshFailure != null) {
                throw refreshFailure;
            }
            return refreshed;
        }

        @Override
        public void revoke(String providerKey, String accessToken) {
            revoked.add(accessToken);
        }
    }

    /** 유니크 제약을 흉내 낸다. 같은 {@code (connectionId, externalMessageId)}는 두 번 들어가지 않는다. */
    public static final class InMemoryReceivedMessages implements ReceivedMessageRepository {

        public final List<ReceivedMessage> saved = new ArrayList<>();

        @Override
        public Optional<ReceivedMessage> findById(UUID id) {
            return saved.stream().filter(message -> message.id().equals(id)).findFirst();
        }

        @Override
        public Optional<ReceivedMessage> saveIfAbsent(ReceivedMessage message) {
            boolean alreadyStored = saved.stream()
                    .anyMatch(stored -> stored.connectionId().equals(message.connectionId())
                            && stored.externalMessageId().equals(message.externalMessageId()));
            if (alreadyStored) {
                return Optional.empty();
            }
            saved.add(message);
            return Optional.of(message);
        }
    }

    public static final class InMemoryMessageSubscriptions implements MessageSubscriptionRepository {

        public final List<MessageSubscription> saved = new ArrayList<>();

        @Override
        public List<MessageSubscription> findAllByConnectionId(UUID connectionId) {
            return saved.stream()
                    .filter(subscription -> subscription.connectionId().equals(connectionId))
                    .toList();
        }

        @Override
        public Optional<MessageSubscription> findByExternalSubscriptionId(String externalSubscriptionId) {
            return saved.stream()
                    .filter(subscription ->
                            subscription.externalSubscriptionId().equals(externalSubscriptionId))
                    .findFirst();
        }

        @Override
        public List<MessageSubscription> saveAll(List<MessageSubscription> subscriptions) {
            saved.addAll(subscriptions);
            return List.copyOf(subscriptions);
        }

        @Override
        public void deleteAll(List<MessageSubscription> subscriptions) {
            saved.removeAll(subscriptions);
        }
    }

    /**
     * 방마다 웹훅을 만드는 제공자를 흉내 낸다. {@code failure}를 채우면 제공자에게 닿지 못한 상황이 된다.
     */
    public static final class RecordingSubscriptionGateway implements MessageSubscriptionGateway {

        /** 연동마다 하나이므로 등록 id는 이 대역이 세는 것으로 충분하다. */
        public final List<String> subscribed = new ArrayList<>();

        public final List<String> unsubscribed = new ArrayList<>();
        public String providerKey = WEBEX;
        public RuntimeException failure;

        @Override
        public String providerKey() {
            return providerKey;
        }

        @Override
        public List<MessageSubscription> subscribe(IntegrationConnection connection, List<IntegrationRoom> rooms) {
            if (failure != null) {
                throw failure;
            }
            String externalSubscriptionId = "hook-" + (subscribed.size() + 1);
            subscribed.add(externalSubscriptionId);
            return List.of(MessageSubscription.create(
                    connection.id(), externalSubscriptionId, "secret-" + externalSubscriptionId));
        }

        @Override
        public void unsubscribe(IntegrationConnection connection, List<MessageSubscription> subscriptions) {
            if (failure != null) {
                throw failure;
            }
            subscriptions.forEach(subscription -> unsubscribed.add(subscription.externalSubscriptionId()));
        }
    }

    /**
     * 이미 본 메시지의 기억. Redis의 {@code SET NX EX}와 같은 규칙이다 — 처음이면 기억하고 참, 수명 안에
     * 다시 물으면 거짓, 수명이 지나면 다시 처음이다. 시계를 테스트가 쥐고 있어 수명이 지나는 것을 기다리지
     * 않고 넘긴다.
     */
    public static final class InMemorySeenMessages implements SeenMessageMemory {

        public final List<RoomMessageKey> forgotten = new ArrayList<>();
        public RuntimeException failure;

        private final Map<RoomMessageKey, Instant> rememberedUntil = new HashMap<>();
        private final Supplier<Instant> now;
        private final Duration retention;

        public InMemorySeenMessages(Supplier<Instant> now, Duration retention) {
            this.now = now;
            this.retention = retention;
        }

        @Override
        public boolean rememberFirstSighting(RoomMessageKey key) {
            if (failure != null) {
                throw failure;
            }
            Instant until = rememberedUntil.get(key);
            if (until != null && now.get().isBefore(until)) {
                return false;
            }
            rememberedUntil.put(key, now.get().plus(retention));
            return true;
        }

        @Override
        public void forget(RoomMessageKey key) {
            forgotten.add(key);
            rememberedUntil.remove(key);
        }
    }

    /**
     * 구성원 확인의 기억. Redis의 {@code SET EX}와 같은 규칙이다 — 수명 안이면 기억한 답, 지나면 없다. 시계를
     * 테스트가 쥔다.
     */
    public static final class InMemoryRoomMemberships implements RoomMembershipMemory {

        public RuntimeException failure;

        private final Map<RoomMemberKey, Boolean> answers = new HashMap<>();
        private final Map<RoomMemberKey, Instant> rememberedUntil = new HashMap<>();
        private final Supplier<Instant> now;
        private final Duration retention;

        public InMemoryRoomMemberships(Supplier<Instant> now, Duration retention) {
            this.now = now;
            this.retention = retention;
        }

        @Override
        public Optional<Boolean> recall(RoomMemberKey key) {
            if (failure != null) {
                throw failure;
            }
            Instant until = rememberedUntil.get(key);
            return until != null && now.get().isBefore(until) ? Optional.of(answers.get(key)) : Optional.empty();
        }

        @Override
        public void remember(RoomMemberKey key, boolean member) {
            if (failure != null) {
                throw failure;
            }
            answers.put(key, member);
            rememberedUntil.put(key, now.get().plus(retention));
        }
    }

    /**
     * 제공자의 구성원 확인 자리에 끼우는 대역. {@code members}에 든 연동만 구성원이고, {@code failing}에 든
     * 연동은 제공자가 답하지 못한다. 누구를 물었는지 {@code asked}에 남는다.
     */
    public static final class StubRoomMembership implements RoomMembershipGateway {

        public final List<UUID> asked = new ArrayList<>();
        public final Set<UUID> members = new HashSet<>();
        public final Set<UUID> failing = new HashSet<>();
        private final String providerKey;

        public StubRoomMembership(String providerKey) {
            this.providerKey = providerKey;
        }

        @Override
        public String providerKey() {
            return providerKey;
        }

        @Override
        public boolean isMember(IntegrationConnection connection, String externalRoomId) {
            asked.add(connection.id());
            if (failing.contains(connection.id())) {
                throw new RoomMembershipUnavailableException("membership endpoint answered 503");
            }
            return members.contains(connection.id());
        }
    }
}
