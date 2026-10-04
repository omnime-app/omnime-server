package com.jaeychoi.omnime.infrastructure.persistence.asset;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface AssetJpaRepository extends JpaRepository<AssetEntity, UUID> {

    Optional<AssetEntity> findByIdAndUserId(UUID id, UUID userId);

    Optional<AssetEntity> findByObjectKeyAndUserId(String objectKey, UUID userId);

    List<AssetEntity> findByIdInAndUserId(Collection<UUID> ids, UUID userId);

    List<AssetEntity> findByUserId(UUID userId);

    /**
     * 자산을 가리키는 외래 키 전부를 본다. 새 표가 자산을 가리키게 되면 여기에 더한다 — {@code AssetBoundaryTest}가 스키마의 외래 키
     * 목록과 이 질의가 어긋나면 실패한다.
     */
    @Query(
            value =
                    """
                    SELECT EXISTS (SELECT 1 FROM teams WHERE image_asset_id = :id)
                        OR EXISTS (SELECT 1 FROM interpretation_assets WHERE asset_id = :id)
                        OR EXISTS (SELECT 1 FROM users WHERE profile_photo_asset_id = :id)
                    """,
            nativeQuery = true)
    boolean isReferenced(@Param("id") UUID id);
}
