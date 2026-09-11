package com.jaeychoi.omnime.infrastructure.persistence.asset;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface AssetJpaRepository extends JpaRepository<AssetEntity, UUID> {

    Optional<AssetEntity> findByIdAndUserId(UUID id, UUID userId);

    Optional<AssetEntity> findByObjectKeyAndUserId(String objectKey, UUID userId);

    List<AssetEntity> findByIdInAndUserId(Collection<UUID> ids, UUID userId);

    List<AssetEntity> findByUserId(UUID userId);
}
