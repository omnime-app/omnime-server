package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface RelevanceAnchorJpaRepository extends JpaRepository<RelevanceAnchorEntity, UUID> {

    List<RelevanceAnchorEntity> findAllByActiveTrue();

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update RelevanceAnchorEntity a set a.embedding = :embedding, a.model = :model where a.id = :id")
    int updateEmbedding(@Param("id") UUID id, @Param("embedding") float[] embedding, @Param("model") String model);
}
