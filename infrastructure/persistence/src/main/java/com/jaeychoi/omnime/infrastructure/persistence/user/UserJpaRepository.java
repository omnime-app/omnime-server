package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface UserJpaRepository extends JpaRepository<UserEntity, UUID> {

    /**
     * 유일성 판정을 {@code ux_users_nickname} 인덱스와 같은 식으로 한다. Java에서 접어서 비교하면
     * Postgres의 {@code lower()}와 어긋나는 문자에서 "비었다고 했는데 저장이 충돌"이 늘어난다.
     * 같은 표현식을 쓰므로 인덱스도 그대로 탄다.
     */
    @Query(
            value =
                    """
                    SELECT EXISTS (
                        SELECT 1 FROM users
                        WHERE lower(normalize(nickname, NFC)) = lower(normalize(cast(:nickname AS text), NFC))
                          AND id <> :userId
                    )
                    """,
            nativeQuery = true)
    boolean existsNicknameOwnedByOtherUser(@Param("nickname") String nickname, @Param("userId") UUID userId);

    /** 살아 있는 사용자만. 행이 남으므로 거르지 않으면 탈퇴한 사용자가 살아 있는 토큰으로 그대로 들어온다. */
    Optional<UserEntity> findByIdAndDeletedAtIsNull(UUID id);

    /** 살아 있는 사람의 프로필 사진. {@code [사용자 id, 자산 id]} 쌍이다. 탈퇴 표시가 있거나 사진이 없는 사람은 빠진다. */
    @Query("SELECT u.id, u.profilePhotoAssetId FROM UserEntity u"
            + " WHERE u.id IN :ids AND u.deletedAt IS NULL AND u.profilePhotoAssetId IS NOT NULL")
    List<Object[]> findLiveProfilePhotos(@Param("ids") Collection<UUID> ids);

    /** 탈퇴 표시만 남고 아직 익명화되지 않은 사용자. 복구와 유예 판정이 이것을 본다. */
    Optional<UserEntity> findByIdAndDeletedAtIsNotNullAndAnonymizedAtIsNull(UUID id);

    /**
     * 탈퇴 표시를 남긴다. <b>닉네임은 건드리지 않는다</b> — 유예 동안 그 이름을 예약해 두어야 복구할 때
     * 되돌릴 것이 없다. 이름은 유예가 끝난 뒤 익명화가 비운다.
     *
     * <p>이미 탈퇴한 행은 건드리지 않는다.
     */
    @Modifying
    @Query(
            value =
                    """
                    UPDATE users
                    SET deleted_at = :deletedAt,
                        updated_at = NOW()
                    WHERE id = :id AND deleted_at IS NULL
                    """,
            nativeQuery = true)
    int softDelete(@Param("id") UUID id, @Param("deletedAt") OffsetDateTime deletedAt);

    /** 탈퇴 표시를 걷는다. 익명화된 계정은 되살리지 않는다 — 되살릴 개인정보가 이미 없다. */
    @Modifying
    @Query(
            value =
                    """
                    UPDATE users
                    SET deleted_at = NULL,
                        updated_at = NOW()
                    WHERE id = :id AND deleted_at IS NOT NULL AND anonymized_at IS NULL
                    """,
            nativeQuery = true)
    int restore(@Param("id") UUID id);

    /**
     * 탈퇴 사유 한 줄. 가입 후 일수는 이 행의 가입 시각에서 센다 — 도메인의 사용자 모델은 가입 시각을 들지 않는다. 표시({@link
     * #softDelete})와 같은 트랜잭션에서 부른다.
     */
    @Modifying
    @Query(
            value =
                    """
                    INSERT INTO withdrawal_feedback (id, user_id, reason, detail, days_since_signup, withdrawn_at)
                    SELECT :id, u.id, :reason, :detail,
                           GREATEST(0, FLOOR(EXTRACT(EPOCH FROM (CAST(:withdrawnAt AS timestamptz) - u.created_at)) / 86400))::int,
                           :withdrawnAt
                    FROM users u
                    WHERE u.id = :userId
                    """,
            nativeQuery = true)
    int insertWithdrawalFeedback(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("reason") String reason,
            @Param("detail") String detail,
            @Param("withdrawnAt") OffsetDateTime withdrawnAt);

    /**
     * 이번 탈퇴의 사유 줄에 복구 시각을 적는다. 앞선 탈퇴의 줄은 이미 복구 시각이 있거나(복구했다) 사람과 끊겼으므로(익명화) 아직 비어
     * 있는 가장 최근 줄이 이번 것이다.
     */
    @Modifying
    @Query(
            value =
                    """
                    UPDATE withdrawal_feedback SET restored_at = :restoredAt
                    WHERE id = (
                        SELECT id FROM withdrawal_feedback
                        WHERE user_id = :userId AND restored_at IS NULL
                        ORDER BY withdrawn_at DESC, id DESC
                        LIMIT 1
                    )
                    """,
            nativeQuery = true)
    int markWithdrawalFeedbackRestored(@Param("userId") UUID userId, @Param("restoredAt") OffsetDateTime restoredAt);

    @Query(
            value =
                    """
                    SELECT id FROM users
                    WHERE deleted_at < :cutoff AND anonymized_at IS NULL
                    ORDER BY deleted_at
                    LIMIT :limit
                    """,
            nativeQuery = true)
    List<UUID> findWithdrawnBefore(@Param("cutoff") OffsetDateTime cutoff, @Param("limit") int limit);

    /** 익명화 여부를 가리지 않는다. 보관 기간이 끝나면 어느 쪽이든 지운다. */
    @Query(
            value =
                    """
                    SELECT id FROM users
                    WHERE deleted_at < :cutoff
                    ORDER BY deleted_at
                    LIMIT :limit
                    """,
            nativeQuery = true)
    List<UUID> findAllWithdrawnBefore(@Param("cutoff") OffsetDateTime cutoff, @Param("limit") int limit);
}
