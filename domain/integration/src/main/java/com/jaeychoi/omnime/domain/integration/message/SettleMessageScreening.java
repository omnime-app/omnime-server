package com.jaeychoi.omnime.domain.integration.message;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;

import lombok.RequiredArgsConstructor;

/**
 * 선별을 끝맺는다. 워커가 판정을 받아 오면 그 결과를 메시지에 적는 것까지가 이 유스케이스의 일이다.
 *
 * <p>판정 자체는 여기 없다. 이 모듈은 무엇이 일정 얘기인지 모르고 알 필요도 없다 — 벡터를 꺼내 주고
 * 답을 받아 적는다.
 */
@RequiredArgsConstructor
public class SettleMessageScreening {

    private final ReceivedMessageRepository messages;
    private final IntegrationConnectionRepository connections;

    /** 판정에 필요한 것을 한데 모아 꺼낸다. 이미 끝난 메시지면 빈 값이다 — 큐가 같은 id를 두 번 줘도 한 번만 처리된다. */
    public Optional<ScreeningCandidate> find(UUID messageId) {
        return messages.findById(messageId)
                .filter(message -> message.screeningStatus() == MessageScreeningStatus.PENDING)
                .flatMap(message -> connections
                        .findById(message.connectionId())
                        .map(connection -> toCandidate(message, connection)));
    }

    /** 오래 {@code PENDING}으로 남은 것. 큐에 싣지 못했거나 워커가 꺼낸 뒤 죽은 메시지들이다. */
    public List<UUID> findStale(Instant threshold, int limit) {
        return messages.findPendingScreeningBefore(threshold, limit);
    }

    public void accept(UUID messageId, Float relevanceScore) {
        messages.markAccepted(messageId, relevanceScore);
    }

    public void reject(UUID messageId, Float relevanceScore) {
        messages.markRejected(messageId, relevanceScore);
    }

    private static ScreeningCandidate toCandidate(ReceivedMessage message, IntegrationConnection connection) {
        return new ScreeningCandidate(
                message.id(), connection.userId(), connection.providerKey(), message.body(), message.embedding());
    }
}
