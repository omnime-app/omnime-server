package com.jaeychoi.omnime.domain.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class DeleteCategoryTest {

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final SeedDefaultCategories seedDefaultCategories = new SeedDefaultCategories(categories);
    private final CreateCategory createCategory = new CreateCategory(categories, user -> 20);
    private final DeleteCategory deleteCategory = new DeleteCategory(categories);

    @Test
    void aSeededCategoryIsDeletedLikeAnyOther() {
        UUID userId = UUID.randomUUID();
        seedDefaultCategories.seed(userId);
        ScheduleCategory schedule = categories
                .findByUserIdAndBuiltInKey(userId, BuiltInCategory.SCHEDULE)
                .orElseThrow();

        deleteCategory.delete(userId, schedule.id());

        assertThat(categories.findByIdAndUserId(schedule.id(), userId)).isEmpty();
        assertThat(categories.findAllByUserId(userId)).hasSize(4);
    }

    @Test
    void everySeededCategoryCanBeDeleted() {
        UUID userId = UUID.randomUUID();
        seedDefaultCategories.seed(userId);

        categories.findAllByUserId(userId).forEach(category -> deleteCategory.delete(userId, category.id()));

        assertThat(categories.findAllByUserId(userId)).isEmpty();
    }

    @Test
    void userCategoryIsDeletedAndOtherCategoriesRemain() {
        UUID userId = UUID.randomUUID();
        seedDefaultCategories.seed(userId);
        ScheduleCategory custom = createCategory.create(userId, new NewCategory("스터디", "#1AA6AD", null));

        deleteCategory.delete(userId, custom.id());

        // 그 카테고리를 쓰던 일정은 무카테고리가 된다. 다른 카테고리로 옮기지 않으므로
        // 여기서 확인할 것은 삭제뿐이다.
        assertThat(categories.findByIdAndUserId(custom.id(), userId)).isEmpty();
        assertThat(categories.findAllByUserId(userId)).hasSize(5);
    }

    @Test
    void anotherUsersCategoryIsReportedAsNotFound() {
        UUID owner = UUID.randomUUID();
        UUID intruder = UUID.randomUUID();
        seedDefaultCategories.seed(owner);
        ScheduleCategory custom = createCategory.create(owner, new NewCategory("스터디", "#1AA6AD", null));

        assertThatThrownBy(() -> deleteCategory.delete(intruder, custom.id()))
                .isInstanceOf(CategoryNotFoundException.class);
        assertThat(categories.findByIdAndUserId(custom.id(), owner)).isPresent();
    }
}
