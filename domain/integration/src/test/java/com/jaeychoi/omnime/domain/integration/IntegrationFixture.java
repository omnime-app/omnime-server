package com.jaeychoi.omnime.domain.integration;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 연동 유스케이스가 쓰는 포트들의 인메모리 대역. 목 프레임워크 대신 작은 구현으로 둔다. */
final class IntegrationFixture {

    static final String WEBEX = "webex";

    private IntegrationFixture() {}

    static IntegrationTokens tokens(String access, String refresh) {
        return new IntegrationTokens(access, refresh, Duration.ofDays(14), Duration.ofDays(90));
    }

    static IntegrationIdentity identity() {
        return new IntegrationIdentity("webex-user-1", "a@example.com", null);
    }

    static final class InMemoryProviders implements IntegrationProviderRepository {

        private final Map<String, IntegrationProvider> byKey = new LinkedHashMap<>();

        InMemoryProviders() {
            add(new IntegrationProvider(WEBEX, "Webex", null, true, false, null, 0));
            add(new IntegrationProvider(
                    "slack", "Slack", URI.create("https://example.com/slack.png"), false, true, null, 1));
        }

        void add(IntegrationProvider provider) {
            byKey.put(provider.key(), provider);
        }

        @Override
        public List<IntegrationProvider> findAll() {
            return List.copyOf(byKey.values());
        }

        @Override
        public Optional<IntegrationProvider> findByKey(String key) {
            return Optional.ofNullable(byKey.get(key));
        }
    }

    static final class InMemoryAuthorizationRequests implements AuthorizationRequestStore {

        final Map<String, AuthorizationRequest> saved = new HashMap<>();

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

    static final class InMemoryConnections implements IntegrationConnectionRepository {

        final Map<UUID, IntegrationConnection> saved = new LinkedHashMap<>();

        @Override
        public List<IntegrationConnection> findAllByUserId(UUID userId) {
            return saved.values().stream()
                    .filter(connection -> connection.userId().equals(userId))
                    .toList();
        }

        @Override
        public Optional<IntegrationConnection> findByIdAndUserId(UUID id, UUID userId) {
            return Optional.ofNullable(saved.get(id))
                    .filter(connection -> connection.userId().equals(userId));
        }

        @Override
        public Optional<IntegrationConnection> findByUserIdAndProviderKeyAndExternalAccountId(
                UUID userId, String providerKey, String externalAccountId) {
            return saved.values().stream()
                    .filter(connection -> connection.userId().equals(userId)
                            && connection.providerKey().equals(providerKey)
                            && connection.externalAccountId().equals(externalAccountId))
                    .findFirst();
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

    static final class InMemoryRooms implements IntegrationRoomRepository {

        final Map<UUID, List<IntegrationRoom>> byConnection = new LinkedHashMap<>();

        @Override
        public List<IntegrationRoom> findAllByConnectionId(UUID connectionId) {
            return byConnection.getOrDefault(connectionId, List.of());
        }

        @Override
        public void replaceAll(UUID connectionId, List<IntegrationRoom> selected) {
            byConnection.put(connectionId, List.copyOf(selected));
        }
    }

    /** 제공자가 지금 돌려주는 방. 테스트가 {@code rooms}를 바꿔 방이 사라지거나 이름이 바뀐 상황을 만든다. */
    static final class StubRoomLookup implements IntegrationRoomLookup {

        List<IntegrationRoom> rooms = List.of();
        RuntimeException failure;

        @Override
        public List<IntegrationRoom> lookup(String providerKey, String accessToken) {
            if (failure != null) {
                throw failure;
            }
            return rooms;
        }
    }

    /** 기본은 성공이다. 실패를 보고 싶은 테스트가 {@code failure}를 채운다. */
    static final class StubOAuth implements IntegrationOAuthGateway {

        final List<String> revoked = new ArrayList<>();
        IntegrationTokens exchanged = tokens("access-1", "refresh-1");
        IntegrationTokens refreshed = tokens("access-2", "refresh-2");
        RuntimeException refreshFailure;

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
}
