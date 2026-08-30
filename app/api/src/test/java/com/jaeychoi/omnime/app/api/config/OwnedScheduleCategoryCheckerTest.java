package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.BuiltInCategory;
import com.jaeychoi.omnime.domain.category.CategoryNotFoundException;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;

/**
 * 수락하며 고른 카테고리의 소유권 판정. {@code schedules.category_id}는 {@code ON DELETE SET NULL}이라
 * 없는 id를 넣어도 DB가 막지 않으므로, 이 확인이 유일한 방어선이다.
 */
class OwnedScheduleCategoryCheckerTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID OTHER_USER_ID = UUID.randomUUID();

    private final FakeCategories categories = new FakeCategories();
    private final OwnedScheduleCategoryChecker checker = new OwnedScheduleCategoryChecker(categories);

    @Test
    void acceptsACategoryTheUserOwns() {
        ScheduleCategory mine = categories.add(USER_ID, "업무");

        assertThatCode(() -> checker.requireOwned(USER_ID, mine.id())).doesNotThrowAnyException();
    }

    /** 남의 카테고리 id로 내 일정을 분류하면 그 사용자의 분류 체계가 내 화면에 새어 들어온다. */
    @Test
    void rejectsAnotherUsersCategory() {
        ScheduleCategory theirs = categories.add(OTHER_USER_ID, "남의 카테고리");

        assertThatThrownBy(() -> checker.requireOwned(USER_ID, theirs.id()))
                .isInstanceOf(CategoryNotFoundException.class);
    }

    @Test
    void rejectsACategoryThatDoesNotExist() {
        assertThatThrownBy(() -> checker.requireOwned(USER_ID, UUID.randomUUID()))
                .isInstanceOf(CategoryNotFoundException.class);
    }

    /** 소유자까지 함께 확인하는 것이 실제 어댑터의 계약이라 대역도 같은 규칙을 지킨다. */
    private static final class FakeCategories implements ScheduleCategoryRepository {

        private final Map<UUID, ScheduleCategory> stored = new LinkedHashMap<>();

        private ScheduleCategory add(UUID userId, String name) {
            ScheduleCategory category = ScheduleCategory.createUserCategory(userId, name, "#6366F1", 0);
            stored.put(category.id(), category);
            return category;
        }

        @Override
        public List<ScheduleCategory> findAllByUserId(UUID userId) {
            return stored.values().stream()
                    .filter(category -> category.userId().equals(userId))
                    .toList();
        }

        @Override
        public Optional<ScheduleCategory> findByIdAndUserId(UUID id, UUID userId) {
            return Optional.ofNullable(stored.get(id))
                    .filter(category -> category.userId().equals(userId));
        }

        @Override
        public Optional<ScheduleCategory> findByUserIdAndBuiltInKey(UUID userId, BuiltInCategory builtInKey) {
            return findAllByUserId(userId).stream()
                    .filter(category -> category.builtInKey() == builtInKey)
                    .findFirst();
        }

        @Override
        public boolean existsByUserIdAndName(UUID userId, String name) {
            return findAllByUserId(userId).stream()
                    .anyMatch(category -> category.name().equals(name));
        }

        @Override
        public long countByUserId(UUID userId) {
            return findAllByUserId(userId).size();
        }

        @Override
        public ScheduleCategory save(ScheduleCategory category) {
            stored.put(category.id(), category);
            return category;
        }

        @Override
        public void deleteById(UUID id) {
            stored.remove(id);
        }
    }
}
