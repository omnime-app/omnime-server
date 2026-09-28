package com.jaeychoi.omnime.infrastructure.persistence.interpretation.view;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/** 요청마다의 보기 답. 여러 요청의 답은 {@code findAllById}로 한 번에 읽는다. */
interface InterpretationJobViewJpaRepository extends JpaRepository<InterpretationJobViewEntity, UUID> {}
