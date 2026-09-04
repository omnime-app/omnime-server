package com.jaeychoi.omnime.domain.schedule.usecase;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.port.ScheduleCategoryOwnership;

/**
 * 카테고리 소유 확인의 시험용 구현. 실제 구현은 {@code app:api}가 {@code domain:category}를 읽어서
 * 하고, 여기서는 <b>확인이 실제로 불렸는지</b>와 거절했을 때 일정에 아무 일도 일어나지 않는지만 본다.
 *
 * <p>기본을 "전부 통과"로 두는 이유는 카테고리를 고르지 않은 일정이 대다수이기 때문이다. 소유권을
 * 다루는 시험만 {@link #owning}으로 만들어 그 짝만 통과시킨다.
 */
public final class InMemoryScheduleCategoryOwnership implements ScheduleCategoryOwnership {

    private final Set<String> owned = new HashSet<>();
    private final boolean enforcing;

    private InMemoryScheduleCategoryOwnership(boolean enforcing) {
        this.enforcing = enforcing;
    }

    /** 무엇을 넘겨도 통과한다. 카테고리가 관심사가 아닌 시험이 쓴다. */
    public static InMemoryScheduleCategoryOwnership allowingAll() {
        return new InMemoryScheduleCategoryOwnership(false);
    }

    /** 적어 둔 짝만 통과한다. 그 밖의 것은 남의 카테고리이거나 없는 카테고리다. */
    public static InMemoryScheduleCategoryOwnership owning(UUID userId, UUID categoryId) {
        InMemoryScheduleCategoryOwnership ownership = new InMemoryScheduleCategoryOwnership(true);
        ownership.owned.add(key(userId, categoryId));
        return ownership;
    }

    @Override
    public void requireOwned(UUID userId, UUID categoryId) {
        if (enforcing && !owned.contains(key(userId, categoryId))) {
            throw new IllegalStateException("category " + categoryId + " does not belong to " + userId);
        }
    }

    private static String key(UUID userId, UUID categoryId) {
        return userId + "/" + categoryId;
    }
}
