package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface ReceivedMessageJpaRepository extends JpaRepository<ReceivedMessageEntity, UUID> {

    boolean existsByConnectionIdAndExternalMessageId(UUID connectionId, String externalMessageId);

    @Query("select m.id from ReceivedMessageEntity m "
            + "where m.screeningStatus = 'PENDING' and m.receivedAt < :threshold order by m.receivedAt")
    List<UUID> findPendingScreeningBefore(@Param("threshold") OffsetDateTime threshold, Limit limit);

    /**
     * 상태를 옮기면서 <b>본문을 함께 지운다.</b> 두 문장으로 나누면 그 사이에 죽었을 때 걸렀다고
     * 표시된 메시지의 본문이 남는다.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ReceivedMessageEntity m set m.screeningStatus = :status, m.relevanceScore = :score, "
            + "m.body = case when :clearBody = true then null else m.body end "
            + "where m.id = :id and m.screeningStatus = 'PENDING'")
    int settle(
            @Param("id") UUID id,
            @Param("status") String status,
            @Param("score") Float score,
            @Param("clearBody") boolean clearBody);
}
