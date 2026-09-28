package com.jaeychoi.omnime.infrastructure.persistence.interpretation.earlier;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/** 요청마다 모델이 본 앞 턴의 번호 표. */
interface InterpretationJobEarlierJpaRepository extends JpaRepository<InterpretationJobEarlierEntity, UUID> {}
