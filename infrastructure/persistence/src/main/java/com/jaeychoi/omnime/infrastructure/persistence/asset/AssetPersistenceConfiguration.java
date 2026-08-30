package com.jaeychoi.omnime.infrastructure.persistence.asset;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jaeychoi.omnime.domain.asset.AssetRepository;

/** {@code domain:asset}이 선언한 포트의 JPA 어댑터를 배선한다. */
@Configuration
class AssetPersistenceConfiguration {

    @Bean
    AssetRepository assetRepository(AssetJpaRepository assets) {
        return new JpaAssetRepository(assets);
    }
}
