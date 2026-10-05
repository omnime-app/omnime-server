package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.RoomOrigin;
import com.jaeychoi.omnime.domain.interpretation.job.RoomPost;

/**
 * 메신저에서 온 요청이 가리키는 행 — 연동과 받아 둔 메시지. 요청이 둘 다 외래 키로 가리키므로 실제로 있어야 저장된다.
 */
final class MessengerRows {

    private final EntityManager entityManager;
    private final TransactionTemplate transactions;

    MessengerRows(EntityManager entityManager, TransactionTemplate transactions) {
        this.entityManager = entityManager;
        this.transactions = transactions;
    }

    /** 연동 하나와 그 연동으로 받아 둔 메시지 하나. */
    record Received(UUID connectionId, UUID messageId) {}

    UUID insertConnection(UUID userId) {
        UUID connectionId = UUID.randomUUID();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery(
                        """
                        INSERT INTO integration_connections
                            (id, user_id, team_id, provider_key, external_account_id, status,
                             access_token_enc, connected_at)
                        VALUES (:id, :userId, gen_random_uuid(), 'slack', :account, 'CONNECTED',
                             decode('00', 'hex'), NOW())
                        """)
                .setParameter("id", connectionId)
                .setParameter("userId", userId)
                .setParameter("account", "team:" + connectionId)
                .executeUpdate());
        return connectionId;
    }

    UUID insertMessage(UUID connectionId) {
        UUID messageId = UUID.randomUUID();
        transactions.executeWithoutResult(status -> entityManager
                .createNativeQuery(
                        """
                        INSERT INTO integration_received_messages
                            (id, connection_id, external_room_id, external_message_id, body_enc,
                             occurred_at, received_at)
                        VALUES (:id, :connectionId, 'room-1', :externalId, '\\x01'::bytea, NOW(), NOW())
                        """)
                .setParameter("id", messageId)
                .setParameter("connectionId", connectionId)
                .setParameter("externalId", "message-" + messageId)
                .executeUpdate());
        return messageId;
    }

    Received insertReceived(UUID userId) {
        UUID connectionId = insertConnection(userId);
        return new Received(connectionId, insertMessage(connectionId));
    }

    /** 받아 둔 메시지 하나로 된 방 묶음 요청. */
    static InterpretationJob bundleJob(UUID userId, Received received, UUID bundleId, String text, Instant at) {
        return InterpretationJob.fromRoom(
                userId,
                "slack",
                new RoomOrigin(received.connectionId(), "room-1", bundleId, null),
                List.of(InterpretationMessage.posted(text, at, new RoomPost(received.messageId(), "A"))),
                at);
    }

    /** 새 연동·메시지 행을 만들어 그것으로 된 방 묶음 요청. */
    InterpretationJob newBundleJob(UUID userId, String text, Instant at) {
        return bundleJob(userId, insertReceived(userId), UUID.randomUUID(), text, at);
    }
}
