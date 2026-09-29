package com.jaeychoi.omnime.infrastructure.persistence.memo;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface MemoJpaRepository extends JpaRepository<MemoEntity, UUID> {

    Optional<MemoEntity> findByIdAndUserId(UUID id, UUID userId);

    long countByUserId(UUID userId);

    List<MemoEntity> findAllByIdInAndUserId(List<UUID> ids, UUID userId);

    @Modifying
    @Query("DELETE FROM MemoEntity m WHERE m.id IN :ids AND m.userId = :userId")
    int deleteOwnedIn(@Param("ids") List<UUID> ids, @Param("userId") UUID userId);

    @Modifying
    @Query("DELETE FROM MemoEntity m WHERE m.id = :id AND m.userId = :userId")
    int deleteOwned(@Param("id") UUID id, @Param("userId") UUID userId);

    /** 첫 페이지. 차례는 인덱스 {@code (user_id, written_at DESC, id DESC)}를 그대로 탄다. */
    @Query(
            value =
                    """
                    SELECT * FROM memos
                    WHERE user_id = :userId
                    ORDER BY written_at DESC, id DESC
                    LIMIT :limit
                    """,
            nativeQuery = true)
    List<MemoEntity> findFirstPage(@Param("userId") UUID userId, @Param("limit") int limit);

    /**
     * 커서 다음 페이지. 행 비교 {@code (written_at, id) < (?, ?)}가 "더 이르거나, 같은 때면 id가 작은" 것을 한 번에 말한다. id는
     * Postgres의 uuid 비교(바이트 단위 무부호)로 가른다.
     */
    @Query(
            value =
                    """
                    SELECT * FROM memos
                    WHERE user_id = :userId
                      AND (written_at, id) < (:writtenAt, :id)
                    ORDER BY written_at DESC, id DESC
                    LIMIT :limit
                    """,
            nativeQuery = true)
    List<MemoEntity> findPageAfter(
            @Param("userId") UUID userId,
            @Param("writtenAt") OffsetDateTime writtenAt,
            @Param("id") UUID id,
            @Param("limit") int limit);

    /**
     * 이 사용자의 메모 칸을 잠근다. 자문 잠금이라 잠글 행이 없어도 된다 — 다투는 것이 아직 없는 행의 개수이기 때문이다. 트랜잭션이
     * 끝나면 풀린다. 해석 한도의 잠금({@code InterpretationJobJpaRepository.lockQuota})과 같은 꼴이다.
     */
    @Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(:namespace, :key)) locked", nativeQuery = true)
    Integer lockMemoCount(@Param("namespace") int namespace, @Param("key") int key);
}
