package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface UserConsentJpaRepository extends JpaRepository<UserConsentEntity, UUID> {

    /**
     * 타입별 최신 행을 고르기 위한 전체 이력 조회. 타입으로 묶고 그 안에서 최신순으로 정렬해 두면
     * 어댑터가 타입마다 첫 번째 행만 취하는 것으로 "최신"을 얻을 수 있다.
     */
    @Query(
            """
            SELECT c FROM UserConsentEntity c
            WHERE c.userId = :userId
            ORDER BY c.type ASC, c.agreedAt DESC, c.id DESC
            """)
    List<UserConsentEntity> findByUserIdOrderByTypeAndAgreedAtDesc(@Param("userId") UUID userId);
}
