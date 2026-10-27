package com.jaeychoi.omnime.domain.notification;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 살아 있는 사용자 목록을 손으로 들고 있는 대역. 넣지 않은 사용자는 탈퇴했거나 없는 것으로 본다.
 *
 * <p>기본이 "없음"인 것이 요점이다. 기본을 "있음"으로 두면 확인을 빠뜨린 유스케이스도 테스트를
 * 통과하는데, 그 빠뜨림이 바로 이 포트가 막으려는 것이다.
 */
public final class InMemoryActiveUsers implements ActiveUserChecker {

    private final Set<UUID> active = new LinkedHashSet<>();
    private final Set<UUID> suspended = new LinkedHashSet<>();

    /** 그 사용자를 살아 있는 것으로 둔다. 편의를 위해 자기 자신을 돌려준다. */
    public InMemoryActiveUsers with(UUID userId) {
        active.add(userId);
        return this;
    }

    /** 탈퇴를 흉내 낸다. */
    public void withdraw(UUID userId) {
        active.remove(userId);
        suspended.remove(userId);
    }

    /** 정지를 흉내 낸다 — 계정은 남아 있지만 살아 있는 것으로 보지 않는다. */
    public void suspend(UUID userId) {
        if (active.remove(userId)) {
            suspended.add(userId);
        }
    }

    @Override
    public boolean isActive(UUID userId) {
        return active.contains(userId);
    }

    @Override
    public boolean existsEvenIfSuspended(UUID userId) {
        return active.contains(userId) || suspended.contains(userId);
    }

    /**
     * 도메인 모듈은 {@code domain:user}의 {@code UserNotFoundException}을 알지 못한다. 실제 구현이
     * 무엇을 던지는지가 아니라 <b>던진다는 사실</b>만 여기서 흉내 낸다.
     */
    @Override
    public void requireActive(UUID userId) {
        if (!isActive(userId)) {
            throw new IllegalStateException("User is not active: " + userId);
        }
    }
}
