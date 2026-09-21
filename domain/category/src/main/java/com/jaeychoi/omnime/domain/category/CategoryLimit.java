package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

/**
 * 한 사람이 <b>직접 만들 수 있는</b> 카테고리 수. 가입 때 심어 준 기본 넷은 여기 들어가지 않는다 —
 * 고른 적 없는 것 때문에 만들 자리가 없으면 "왜 쓰지도 않는 회의 때문에 못 만들지"가 된다.
 *
 * <p>요금제를 도메인이 알면 안 되므로 포트로 둔다. 무엇이 이 수를 정하는지는 {@code app:api}가 맡는다.
 */
public interface CategoryLimit {

    int maxOwnCategoriesFor(UUID userId);
}
