package com.jaeychoi.omnime.domain.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class CreateCategoryTest {

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final CreateCategory createCategory = new CreateCategory(categories);

    @Test
    void createsAUserCategory() {
        UUID userId = UUID.randomUUID();

        ScheduleCategory created = createCategory.create(userId, new NewCategory("스터디", "teal"));

        assertThat(created.name()).isEqualTo("스터디");
        assertThat(created.color()).isEqualTo(CategoryColor.TEAL);
        assertThat(created.isBuiltIn()).isFalse();
    }

    @Test
    void duplicateNameForTheSameUserIsRejected() {
        UUID userId = UUID.randomUUID();
        createCategory.create(userId, new NewCategory("스터디", "teal"));

        assertThatThrownBy(() -> createCategory.create(userId, new NewCategory("스터디", "pink")))
                .isInstanceOf(CategoryNameAlreadyExistsException.class);
    }

    @Test
    void sameNameIsAllowedForDifferentUsers() {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        createCategory.create(userId, new NewCategory("스터디", "teal"));

        ScheduleCategory created = createCategory.create(otherUserId, new NewCategory("스터디", "pink"));

        assertThat(created.name()).isEqualTo("스터디");
    }

    @Test
    void exceedingTwentyCategoriesPerUserIsRejected() {
        UUID userId = UUID.randomUUID();
        for (int i = 0; i < 20; i++) {
            createCategory.create(userId, new NewCategory("cat" + i, "teal"));
        }

        assertThatThrownBy(() -> createCategory.create(userId, new NewCategory("cat20", "teal")))
                .isInstanceOf(CategoryLimitExceededException.class);
    }
}
