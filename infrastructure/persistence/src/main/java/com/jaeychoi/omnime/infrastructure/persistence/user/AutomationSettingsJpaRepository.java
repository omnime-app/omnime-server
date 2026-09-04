package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface AutomationSettingsJpaRepository extends JpaRepository<AutomationSettingsEntity, UUID> {

    /** 없는 행을 지우는 것은 실패가 아니다. {@code deleteById}는 없으면 예외이므로 벌크 삭제를 쓴다. */
    @Modifying
    @Query("DELETE FROM AutomationSettingsEntity settings WHERE settings.userId = :userId")
    void deleteByUserId(@Param("userId") UUID userId);
}
