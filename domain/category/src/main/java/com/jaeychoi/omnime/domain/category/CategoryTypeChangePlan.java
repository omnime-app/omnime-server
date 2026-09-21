package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

/**
 * 성격을 바꿀 때 그 종류의 <b>일정</b>을 어떻게 정리할지.
 *
 * <p>{@code domain:category}는 일정을 알지 못하므로 포트로 둔다. 두 도메인을 함께 아는 곳은
 * {@code app:api}뿐이다 — {@code CategoryUsage}와 같은 자리다.
 */
public interface CategoryTypeChangePlan {

    /** 아무것도 바꾸지 않고 무슨 일이 일어날지만 센다. */
    CategoryTypeChangeEffects preview(UUID userId, UUID categoryId, CategoryType from, CategoryType to);

    /**
     * 실제로 정리한다. <b>한 단위로 일어나야 한다</b> — 중간에 끊기면 성격은 할 일인데 단계가 그대로
     * 남아 어느 화면에서도 볼 수 없는 행이 된다.
     *
     * @param recurrence 챌린지로 갈 때 받을 반복 이름({@code DAILY}/{@code WEEKLY}/…).
     *     {@code domain:schedule}의 이름을 그대로 쓴다 — 카테고리가 반복이라는 개념을 알 까닭이 없어
     *     타입으로 받지 않는다. 그 밖의 경우에는 {@code null}이다
     */
    void apply(UUID userId, UUID categoryId, CategoryType from, CategoryType to, String recurrence);
}
