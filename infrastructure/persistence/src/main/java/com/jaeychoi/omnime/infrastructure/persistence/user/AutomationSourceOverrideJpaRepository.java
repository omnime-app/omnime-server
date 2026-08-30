package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface AutomationSourceOverrideJpaRepository
        extends JpaRepository<AutomationSourceOverrideEntity, AutomationSourceOverrideId> {

    List<AutomationSourceOverrideEntity> findByUserId(UUID userId);

    /**
     * 파생 삭제 대신 벌크 삭제 쿼리를 쓴다. 파생 삭제는 영속성 컨텍스트에 제거를 예약할 뿐이라 같은
     * 트랜잭션에서 곧바로 새 재정의를 insert하면 flush 순서에 따라 기본키 충돌이 날 수 있다.
     */
    @Modifying
    @Query("DELETE FROM AutomationSourceOverrideEntity o WHERE o.userId = :userId")
    void deleteByUserId(@Param("userId") UUID userId);
}
