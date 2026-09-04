package com.jaeychoi.omnime.domain.schedule.port;

import java.util.UUID;

/**
 * 일정에 붙이려는 카테고리가 실제로 그 사용자의 것인지 확인한다.
 *
 * <p>카테고리는 {@code domain:category}의 것이고 도메인 모듈끼리는 서로 의존하지 않는다. 엮는 일은
 * {@code app:api}가 한다 — 제안 수락 경로가 쓰는 {@code ScheduleCategoryChecker}와 같은 이유의
 * 포트이고, 구현도 그것과 같은 하나다.
 *
 * <p>확인이 없으면 남의 카테고리 id를 그대로 붙일 수 있다. {@code schedules.category_id}는
 * {@code ON DELETE SET NULL}이라 DB가 막지 않고, 그 카테고리의 주인이 카테고리를 지우는 순간 남의
 * 일정이 조용히 무카테고리가 된다.
 */
public interface ScheduleCategoryOwnership {

    /** 그 사용자의 카테고리가 아니면 예외를 던진다. 없는 것과 남의 것을 구분해서 알리지 않는다. */
    void requireOwned(UUID userId, UUID categoryId);
}
