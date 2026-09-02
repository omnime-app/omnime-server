package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface AdminJpaRepository extends JpaRepository<AdminEntity, UUID> {

    Optional<AdminEntity> findByEmail(String email);

    /**
     * 마지막 로그인 시각만 갱신한다. 엔티티를 통째로 다시 쓰지 않는 이유는, 로그인이 비밀번호 해시를
     * 포함한 모든 컬럼을 건드릴 이유가 없어서다.
     *
     * <p>{@code @Transactional}이 어댑터가 아니라 여기 붙는 이유는, 어댑터가 {@code final}이라
     * CGLIB 프록시를 만들 수 없기 때문이다 — 이 저장소의 다른 리포지터리도 같은 자리에 붙인다.
     */
    @Transactional
    @Modifying
    @Query("update AdminEntity a set a.lastSignedInAt = :signedInAt, a.updatedAt = :signedInAt where a.id = :id")
    void touchSignedInAt(@Param("id") UUID id, @Param("signedInAt") OffsetDateTime signedInAt);
}
