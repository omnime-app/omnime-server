package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.OffsetDateTime;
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

    /**
     * 탈퇴 표시를 남기고 닉네임에 접두어를 붙인다. <b>접두어가 유니크 제약을 풀어 준다</b> — 행이
     * 남으면 {@code ux_users_nickname} 때문에 쓰던 닉네임을 아무도 다시 쓸 수 없다.
     *
     * <p>{@code left(...)}로 자르는 이유는 컬럼이 50자이기 때문이다. 접두어가 16자라 원래 이름은 34자
     * 까지만 남는데, 지운 계정의 이름을 온전히 보관하는 것이 목적이 아니라 자리를 비우는 것이 목적이다.
     *
     * <p>이미 탈퇴한 행은 건드리지 않는다. 두 번 부르면 접두어가 두 겹으로 붙는다.
     */
    @Modifying
    @Query(
            value =
                    """
                    UPDATE users
                    SET deleted_at = :deletedAt,
                        nickname = left(:prefix || nickname, 50),
                        updated_at = NOW()
                    WHERE id = :id AND deleted_at IS NULL
                    """,
            nativeQuery = true)
    int softDelete(@Param("id") UUID id, @Param("prefix") String prefix, @Param("deletedAt") OffsetDateTime deletedAt);
}
