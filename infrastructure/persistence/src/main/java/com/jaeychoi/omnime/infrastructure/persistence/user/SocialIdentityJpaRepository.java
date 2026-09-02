package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;

interface SocialIdentityJpaRepository extends JpaRepository<SocialIdentityEntity, UUID> {

    Optional<SocialIdentityEntity> findByProviderAndSubject(SocialProvider provider, String subject);

    Optional<SocialIdentityEntity> findByUserId(UUID userId);

    /**
     * 탈퇴한 사용자의 소셜 신원에 접두어를 붙인다. <b>{@code (provider, subject)} 유니크를 풀어 주는
     * 것이 목적이다</b> — 풀지 않으면 같은 소셜 계정으로 다시 가입할 수 없다.
     *
     * <p>이메일에도 붙인다. 탈퇴한 계정의 연락처가 원래 모습 그대로 남아 있을 이유가 없다.
     */
    @Modifying
    @Query(
            value =
                    """
                    UPDATE social_identities
                    SET subject = left(:prefix || subject, 255),
                        email = CASE WHEN email IS NULL THEN NULL ELSE left(:prefix || email, 320) END
                    WHERE user_id = :userId
                    """,
            nativeQuery = true)
    int detachWithdrawn(@Param("userId") UUID userId, @Param("prefix") String prefix);
}
