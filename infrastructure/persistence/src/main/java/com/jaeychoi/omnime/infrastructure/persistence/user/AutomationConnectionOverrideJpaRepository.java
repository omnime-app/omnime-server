package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface AutomationConnectionOverrideJpaRepository
        extends JpaRepository<AutomationConnectionOverrideEntity, AutomationConnectionOverrideId> {

    List<AutomationConnectionOverrideEntity> findByUserId(UUID userId);

    /** 출처 재정의와 같은 이유로 벌크 삭제다 — 파생 삭제는 flush 순서에 따라 기본키 충돌을 낸다. */
    @Modifying
    @Query("DELETE FROM AutomationConnectionOverrideEntity o WHERE o.userId = :userId")
    void deleteByUserId(@Param("userId") UUID userId);
}
