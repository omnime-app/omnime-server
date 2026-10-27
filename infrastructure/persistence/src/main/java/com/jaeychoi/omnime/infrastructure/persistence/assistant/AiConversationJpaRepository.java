package com.jaeychoi.omnime.infrastructure.persistence.assistant;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;

interface AiConversationJpaRepository extends JpaRepository<AiConversationEntity, UUID> {

    Optional<AiConversationEntity> findFirstByUserIdAndChannelOrderByLastMessageAtDesc(
            UUID userId, AgentChannel channel);

    Optional<AiConversationEntity> findByIdAndUserId(UUID id, UUID userId);

    @Modifying
    @Query("DELETE FROM AiConversationEntity c WHERE c.lastMessageAt < :before")
    int deleteInactiveSince(Instant before);
}
