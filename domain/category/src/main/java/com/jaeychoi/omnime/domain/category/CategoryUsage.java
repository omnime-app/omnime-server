package com.jaeychoi.omnime.domain.category;

import java.util.Map;
import java.util.UUID;

/**
 * 카테고리마다 그것을 쓰는 일정이 몇 건인지.
 *
 * <p><b>개발자에게만 의미 있는 값이 아니다.</b> 한도에 막힌 사람이 무엇을 지울지 정하는 유일한 근거다 —
 * 0건인 카테고리는 지워도 잃을 것이 없다. 이 판단에 쓰이지 않았다면 내려보내지 않았을 값이다.
 *
 * <p>{@code domain:category}는 일정을 알지 못하므로 포트로 둔다. 세는 일은 {@code app:api}가 맡는다.
 */
public interface CategoryUsage {

    /**
     * 한 사람의 카테고리별 일정 수. <b>한 번에 다 돌려준다</b> — 카테고리마다 한 번씩 물으면 목록 한 번에
     * 질의가 스무 번 난다.
     *
     * <p>0건인 카테고리는 키가 없을 수 있다. 읽는 쪽이 0으로 본다.
     */
    Map<UUID, Long> countsByCategoryId(UUID userId);
}
