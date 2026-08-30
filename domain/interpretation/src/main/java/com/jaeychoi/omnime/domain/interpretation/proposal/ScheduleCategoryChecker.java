package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

/**
 * 사용자가 수락하며 고른 카테고리가 실제로 그 사용자의 것인지 확인한다.
 *
 * <p>카테고리는 {@code domain:category}의 것이고 {@code domain:interpretation}은 그 모듈을 알지 못한다.
 * 엮는 일은 {@code app:api}가 한다 — {@link ConfirmedScheduleCreator}와 같은 이유의 포트다.
 *
 * <p>{@code schedules.category_id}는 {@code ON DELETE SET NULL}이라 없는 카테고리를 넣어도 DB가 막지
 * 않는다. 남의 카테고리나 없는 카테고리를 걸러내는 일은 이 확인만이 한다.
 */
public interface ScheduleCategoryChecker {

    /** 그 사용자의 카테고리가 아니면 예외를 던진다. 없는 것과 남의 것을 구분해서 알리지 않는다. */
    void requireOwned(UUID userId, UUID categoryId);
}
