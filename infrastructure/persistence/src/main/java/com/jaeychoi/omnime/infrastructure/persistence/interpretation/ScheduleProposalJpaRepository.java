package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ScheduleProposalJpaRepository extends JpaRepository<ScheduleProposalEntity, UUID> {

    Optional<ScheduleProposalEntity> findByIdAndUserId(UUID id, UUID userId);

    /**
     * <b>{@code createdAt}만으로는 차례가 정해지지 않는다.</b> 값을 DB {@code NOW()}가 채우는데
     * 그것은 트랜잭션 시작 시각이라, 한 입력에서 나온 제안들을 한 트랜잭션에 저장하면 전부 같은 값이
     * 된다. id는 UUIDv7이라 그 자체가 생성 순서다.
     */
    @Query("SELECT p FROM ScheduleProposalEntity p WHERE p.userId = :userId AND p.status = :status "
            + "ORDER BY p.createdAt DESC, p.id DESC")
    List<ScheduleProposalEntity> findByUserIdAndStatusOrderByCreatedAtDesc(
            @Param("userId") UUID userId, @Param("status") String status);

    List<ScheduleProposalEntity> findByUserIdAndIdIn(UUID userId, Collection<UUID> ids);

    List<ScheduleProposalEntity> findByUserIdAndGroupIdIn(UUID userId, Collection<UUID> groupIds);

    @Query(
            """
            SELECT p.groupId, COUNT(p) FROM ScheduleProposalEntity p
             WHERE p.userId = :userId AND p.groupId IN :groupIds
             GROUP BY p.groupId
            """)
    List<Object[]> countByGroupId(@Param("userId") UUID userId, @Param("groupIds") Collection<UUID> groupIds);
}
