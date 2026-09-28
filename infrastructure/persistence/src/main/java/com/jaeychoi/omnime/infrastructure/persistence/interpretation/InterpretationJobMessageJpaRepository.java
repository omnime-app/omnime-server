package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 해석 요청에 담긴 말. 잡과 따로 두는 이유는 {@link InterpretationJobMessageEntity}에 적어 뒀다. */
interface InterpretationJobMessageJpaRepository extends JpaRepository<InterpretationJobMessageEntity, UUID> {

    /**
     * 잡 여럿의 말을 <b>한 번에</b> 읽는다. 목록(기록·보관함)이 잡마다 따로 물으면 한 페이지가 N+1이다. 잡 안에서는 보낸
     * 차례다.
     */
    @Query(
            """
            SELECT m FROM InterpretationJobMessageEntity m
             WHERE m.jobId IN :jobIds
             ORDER BY m.jobId, m.seq
            """)
    List<InterpretationJobMessageEntity> findByJobIds(@Param("jobIds") Collection<UUID> jobIds);

    /** 이미 들어 있는 말 수. 잡을 다시 저장할 때 새로 붙은 말만 넣는 데 쓴다. */
    long countByJobId(UUID jobId);

    Optional<InterpretationJobMessageEntity> findByUserIdAndClientMessageId(UUID userId, UUID clientMessageId);

    /** 이 받아 둔 메시지 가운데 하나라도 이미 요청에 담겼는지. {@code ux_interpretation_job_messages_source_message}와 같은 판정이다. */
    boolean existsBySourceMessageIdIn(Collection<UUID> sourceMessageIds);
}
