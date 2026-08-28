package com.jaeychoi.omnime.infrastructure.persistence;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.jaeychoi.omnime.domain.user.SocialProvider;

interface SocialIdentityJpaRepository extends JpaRepository<SocialIdentityEntity, java.util.UUID> {

    Optional<SocialIdentityEntity> findByProviderAndSubject(SocialProvider provider, String subject);
}
