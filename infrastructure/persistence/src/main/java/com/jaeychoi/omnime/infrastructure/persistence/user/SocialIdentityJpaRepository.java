package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;

interface SocialIdentityJpaRepository extends JpaRepository<SocialIdentityEntity, UUID> {

    Optional<SocialIdentityEntity> findByProviderAndSubject(SocialProvider provider, String subject);

    Optional<SocialIdentityEntity> findByUserId(UUID userId);
}
