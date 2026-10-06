package com.jaeychoi.omnime.domain.schedule.port;

import java.util.UUID;

/**
 * "이 일정부터 앞으로 전부"(계열 쪼개기)를 허용하지 않는 종류 — 챌린지와 기념일(2026-09-25 결정 Q-B).
 *
 * <p>{@code domain:schedule}은 종류의 성격을 알지 못하므로 포트로 둔다. {@link DeadlineCategories}와 같은 꼴이다.
 */
@FunctionalInterface
public interface UnsplittableCategories {

    /** 종류가 없으면({@code categoryId}가 비었으면) 쪼갤 수 있다. */
    boolean contains(UUID userId, UUID categoryId);

    /**
     * 종류가 없는 모임 일정 중 성격이 챌린지·기념일인 것인가 — 모임 일정은 성격이 일정에 적혀 있어 종류 id로 가를 수 없다. 모임 일정을
     * 모르는 조립은 언제나 거짓이다.
     */
    default boolean containsTeamSchedule(UUID scheduleId) {
        return false;
    }
}
