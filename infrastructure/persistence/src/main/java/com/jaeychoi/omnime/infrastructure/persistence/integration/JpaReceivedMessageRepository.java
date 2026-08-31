package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;

import com.jaeychoi.omnime.domain.integration.message.MessageScreeningStatus;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessage;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessageRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 멱등성의 판정은 {@code (connection_id, external_message_id)} 유니크 제약이 한다.
 *
 * <p>미리 보는 검사만으로는 서지 않는다 — 제공자가 같은 이벤트를 두 번 보내고 그 둘이 동시에 처리되면
 * 검사를 둘 다 통과한다. 그래서 삽입이 제약에 걸린 것을 <b>정상적인 결과</b>로 다루고 빈 값을 돌려준다.
 *
 * <p>선별 결과를 적는 두 메서드는 {@code PENDING}인 행만 옮긴다. 큐가 같은 id를 두 번 줘도 결과가
 * 한 번만 적히고, 스윕과 워커가 같은 메시지를 동시에 집어도 뒤늦은 쪽이 앞선 판정을 덮지 않는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaReceivedMessageRepository implements ReceivedMessageRepository {

    private final ReceivedMessageJpaRepository messages;

    @Override
    public Optional<ReceivedMessage> findById(UUID id) {
        return messages.findById(id).map(ReceivedMessageEntity::toDomain);
    }

    @Override
    public boolean existsByConnectionIdAndExternalMessageId(UUID connectionId, String externalMessageId) {
        return messages.existsByConnectionIdAndExternalMessageId(connectionId, externalMessageId);
    }

    @Override
    public Optional<ReceivedMessage> saveIfAbsent(ReceivedMessage message) {
        if (existsByConnectionIdAndExternalMessageId(message.connectionId(), message.externalMessageId())) {
            return Optional.empty();
        }
        try {
            return Optional.of(
                    messages.saveAndFlush(ReceivedMessageEntity.from(message)).toDomain());
        } catch (DataIntegrityViolationException alreadyStored) {
            // 같은 이벤트가 동시에 두 번 들어왔다. 먼저 들어간 쪽이 이겼고 잃은 것은 없다.
            return Optional.empty();
        }
    }

    @Override
    public List<UUID> findPendingScreeningBefore(Instant threshold, int limit) {
        return messages.findPendingScreeningBefore(threshold.atOffset(ZoneOffset.UTC), Limit.of(limit));
    }

    @Override
    public void markAccepted(UUID id, Float relevanceScore) {
        messages.settle(id, MessageScreeningStatus.ACCEPTED.name(), relevanceScore, false);
    }

    @Override
    public void markRejected(UUID id, Float relevanceScore) {
        messages.settle(id, MessageScreeningStatus.REJECTED.name(), relevanceScore, true);
    }
}
