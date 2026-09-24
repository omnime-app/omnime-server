package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.UUID;

/**
 * 일정 하나의 저장된 의미 벡터(제목 + 설명, {@link EmbeddingRole#PASSAGE}). 날짜 없이 이름만 말한 요청이 가까운
 * 일정 밖을 가리킬 때 {@link ResolveScheduleTarget}이 질의 벡터와 견줘 후보를 더 모은다.
 *
 * <p>배열인 까닭은 한 번에 수천 건을 견주기 때문이다 — 원소마다 상자를 씌우면 요청 하나가 수백만 개의 객체를 만든다.
 */
public record ScheduleMeaningVector(UUID scheduleId, float[] vector) {}
