package com.jaeychoi.omnime.infrastructure.persistence.assistant;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface AiConversationMessageJpaRepository extends JpaRepository<AiConversationMessageEntity, UUID> {

    @Query("SELECT COALESCE(MAX(m.seq), 0) FROM AiConversationMessageEntity m WHERE m.conversationId = :conversationId")
    int lastSeq(UUID conversationId);

    @Query("SELECT m FROM AiConversationMessageEntity m WHERE m.conversationId = :conversationId ORDER BY m.seq DESC")
    List<AiConversationMessageEntity> newestFirst(UUID conversationId, Pageable page);

    @Modifying
    @Query("DELETE FROM AiConversationMessageEntity m WHERE m.createdAt < :before")
    int deleteCreatedBefore(Instant before);
}
