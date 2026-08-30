package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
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
}
