package com.jaeychoi.omnime.domain.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class UpdateCategoryTest {

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final SeedDefaultCategories seedDefaultCategories = new SeedDefaultCategories(categories);
    private final UpdateCategory updateCategory = new UpdateCategory(categories);

    @Test
    void builtInCategoryNameAndColorCanBeChanged() {
        UUID userId = UUID.randomUUID();
        seedDefaultCategories.seed(userId);
        ScheduleCategory meeting = categories
                .findByUserIdAndBuiltInKey(userId, BuiltInCategory.MEETING)
                .orElseThrow();

        ScheduleCategory updated = updateCategory.update(userId, meeting.id(), new CategoryUpdate("업무 회의", "red"));

        assertThat(updated.name()).isEqualTo("업무 회의");
        assertThat(updated.color()).isEqualTo(CategoryColor.RED);
        assertThat(updated.isBuiltIn()).isTrue();
        assertThat(updated.builtInKey()).isEqualTo(BuiltInCategory.MEETING);
    }

    @Test
    void renamingToAnExistingNameIsRejected() {
        UUID userId = UUID.randomUUID();
        seedDefaultCategories.seed(userId);
        ScheduleCategory meeting = categories
                .findByUserIdAndBuiltInKey(userId, BuiltInCategory.MEETING)
                .orElseThrow();

        assertThatThrownBy(() -> updateCategory.update(userId, meeting.id(), new CategoryUpdate("마감", null)))
                .isInstanceOf(CategoryNameAlreadyExistsException.class);
    }

    @Test
    void anotherUsersCategoryIsReportedAsNotFound() {
        UUID owner = UUID.randomUUID();
        UUID intruder = UUID.randomUUID();
        seedDefaultCategories.seed(owner);
        ScheduleCategory meeting = categories
                .findByUserIdAndBuiltInKey(owner, BuiltInCategory.MEETING)
                .orElseThrow();

        assertThatThrownBy(() -> updateCategory.update(intruder, meeting.id(), new CategoryUpdate("탈취", null)))
                .isInstanceOf(CategoryNotFoundException.class);
    }
}
