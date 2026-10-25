package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

// CALENDAR-TABLES-LEGACY: calendar_sync_identities를 읽고 쓴다 — A2에서 새 캘린더 표로 옮기고 B에서
// 지운다(calendar-tables-redesign-2026-10-26).
interface CalendarSyncIdentityJpaRepository extends JpaRepository<CalendarSyncIdentityEntity, UUID> {

    /**
     * 이미 있으면 아무것도 하지 않는다. 판정은 {@code user_id} 기본키가 한다.
     *
     * <p>읽고 나서 넣는 방식이면 앱이 처음 뜨며 두 번 부르거나 기기 두 대가 겹칠 때 둘 다 "없음"을
     * 보고 둘 다 넣는다. {@code DO NOTHING}은 상대 트랜잭션이 아직 커밋 전이면 그 결말까지 기다렸다가
     * 판정하므로, 겹친 두 요청 중 하나만 실제로 들어간다.
     *
     * <p>{@code DO UPDATE}가 아니라 {@code DO NOTHING}인 것이 핵심이다. 덮어쓰면 이미 그 값으로 서명해
     * 기기 캘린더에 남긴 표시가 전부 남의 것으로 보이게 된다.
     *
     * <p>{@code user_id}에 CAST를 붙이는 이유는 Hibernate가 UUID 파라미터를 바이너리로 보내
     * PostgreSQL이 타입을 결정하지 못하기 때문이다.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                    INSERT INTO calendar_sync_identities (user_id, secret)
                    VALUES (CAST(:userId AS uuid), :secret)
                    ON CONFLICT (user_id) DO NOTHING
                    """,
            nativeQuery = true)
    void insertIfAbsent(@Param("userId") UUID userId, @Param("secret") String secret);

    /** 탈퇴 정리. 없는 행을 지우는 것은 실패가 아니라 벌크 삭제를 쓴다. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from CalendarSyncIdentityEntity identity where identity.userId = :userId")
    void deleteByUserId(@Param("userId") UUID userId);
}
