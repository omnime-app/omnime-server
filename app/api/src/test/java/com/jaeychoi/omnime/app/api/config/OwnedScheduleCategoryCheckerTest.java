package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.CategoryNotFoundException;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;

/**
 * 수락하며 고른 카테고리의 소유권 판정. {@code schedules.category_id}는 {@code ON DELETE SET NULL}이라
 * 없는 id를 넣어도 DB가 막지 않으므로, 이 확인이 유일한 방어선이다.
 */
class OwnedScheduleCategoryCheckerTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID OTHER_USER_ID = UUID.randomUUID();

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final OwnedScheduleCategoryChecker checker = new OwnedScheduleCategoryChecker(categories);

    @Test
    void acceptsACategoryTheUserOwns() {
        ScheduleCategory mine = add(USER_ID, "업무");

        assertThatCode(() -> checker.requireOwned(USER_ID, mine.id())).doesNotThrowAnyException();
    }

    /** 남의 카테고리 id로 내 일정을 분류하면 그 사용자의 분류 체계가 내 화면에 새어 들어온다. */
    @Test
    void rejectsAnotherUsersCategory() {
        ScheduleCategory theirs = add(OTHER_USER_ID, "남의 카테고리");

        assertThatThrownBy(() -> checker.requireOwned(USER_ID, theirs.id()))
                .isInstanceOf(CategoryNotFoundException.class);
    }

    @Test
    void rejectsACategoryThatDoesNotExist() {
        assertThatThrownBy(() -> checker.requireOwned(USER_ID, UUID.randomUUID()))
                .isInstanceOf(CategoryNotFoundException.class);
    }

    /** 소유자를 가진 카테고리 하나. 소유권 판정에 필요한 것은 주인과 id뿐이라 나머지는 아무 값이나 둔다. */
    private ScheduleCategory add(UUID userId, String name) {
        return categories.save(ScheduleCategory.createUserCategory(userId, name, "#6366F1", CategoryType.PLAIN, 0));
    }
}
