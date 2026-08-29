package com.jaeychoi.omnime.domain.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class DeleteCategoryTest {

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final SeedDefaultCategories seedDefaultCategories = new SeedDefaultCategories(categories);
    private final CreateCategory createCategory = new CreateCategory(categories);
    private final DeleteCategory deleteCategory = new DeleteCategory(categories);

    @Test
    void builtInCategoryCannotBeDeleted() {
        UUID userId = UUID.randomUUID();
        seedDefaultCategories.seed(userId);
        ScheduleCategory meeting = categories
                .findByUserIdAndBuiltInKey(userId, BuiltInCategory.MEETING)
                .orElseThrow();

        assertThatThrownBy(() -> deleteCategory.delete(userId, meeting.id()))
                .isInstanceOf(BuiltInCategoryCannotBeDeletedException.class);
        assertThat(categories.findByIdAndUserId(meeting.id(), userId)).isPresent();
    }

    @Test
    void userCategoryIsDeletedAndItsSchedulesAreReassignedToMeeting() {
        UUID userId = UUID.randomUUID();
        seedDefaultCategories.seed(userId);
        ScheduleCategory meeting = categories
                .findByUserIdAndBuiltInKey(userId, BuiltInCategory.MEETING)
                .orElseThrow();
        ScheduleCategory custom = createCategory.create(userId, new NewCategory("스터디", "teal"));

        deleteCategory.delete(userId, custom.id());

        assertThat(categories.findByIdAndUserId(custom.id(), userId)).isEmpty();
        assertThat(categories.reassignedCalls)
                .containsExactly(new InMemoryScheduleCategoryRepository.ReassignCall(custom.id(), meeting.id()));
    }

    @Test
    void anotherUsersCategoryIsReportedAsNotFound() {
        UUID owner = UUID.randomUUID();
        UUID intruder = UUID.randomUUID();
        seedDefaultCategories.seed(owner);
        ScheduleCategory custom = createCategory.create(owner, new NewCategory("스터디", "teal"));

        assertThatThrownBy(() -> deleteCategory.delete(intruder, custom.id()))
                .isInstanceOf(CategoryNotFoundException.class);
        assertThat(categories.findByIdAndUserId(custom.id(), owner)).isPresent();
    }
}
