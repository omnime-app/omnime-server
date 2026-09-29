package com.jaeychoi.omnime.domain.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class UpdateCategoryTest {

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final SeedDefaultCategories seedDefaultCategories = new SeedDefaultCategories(categories);
    private final UpdateCategory updateCategory = new UpdateCategory(categories);

    @Test
    void aSeededCategoryNameAndColorCanBeChanged() {
        UUID userId = UUID.randomUUID();
        ScheduleCategory meeting = seedAndFindMeeting(userId);

        ScheduleCategory updated =
                updateCategory.update(userId, meeting.id(), new CategoryUpdate("업무 회의", "#E64545", null));

        assertThat(updated.name()).isEqualTo("업무 회의");
        assertThat(updated.color()).isEqualTo("#E64545");
        assertThat(updated.builtInKey()).isEqualTo(BuiltInCategory.SCHEDULE);
    }

    @Test
    void storesTheColorInUppercaseWhateverCaseWasGiven() {
        UUID userId = UUID.randomUUID();
        ScheduleCategory meeting = seedAndFindMeeting(userId);

        ScheduleCategory updated =
                updateCategory.update(userId, meeting.id(), new CategoryUpdate(null, "#e64545", null));

        assertThat(updated.color()).isEqualTo("#E64545");
    }

    @ParameterizedTest
    @ValueSource(strings = {"#FFF", "red", "#GGGGGG", "#FFFFFFFF", "FFFFFF", ""})
    void aColorThatIsNotASixDigitHexIsRejected(String color) {
        UUID userId = UUID.randomUUID();
        ScheduleCategory meeting = seedAndFindMeeting(userId);

        assertThatThrownBy(() -> updateCategory.update(userId, meeting.id(), new CategoryUpdate(null, color, null)))
                .isInstanceOf(InvalidCategoryColorException.class);
    }

    @Test
    void renamingToAnExistingNameIsRejected() {
        UUID userId = UUID.randomUUID();
        ScheduleCategory meeting = seedAndFindMeeting(userId);

        assertThatThrownBy(() -> updateCategory.update(userId, meeting.id(), new CategoryUpdate("할 일", null, null)))
                .isInstanceOf(CategoryNameAlreadyExistsException.class);
    }

    @Test
    void anotherUsersCategoryIsReportedAsNotFound() {
        UUID owner = UUID.randomUUID();
        UUID intruder = UUID.randomUUID();
        ScheduleCategory meeting = seedAndFindMeeting(owner);

        assertThatThrownBy(() -> updateCategory.update(intruder, meeting.id(), new CategoryUpdate("탈취", null, null)))
                .isInstanceOf(CategoryNotFoundException.class);
    }

    private ScheduleCategory seedAndFindMeeting(UUID userId) {
        seedDefaultCategories.seed(userId);
        return categories
                .findByUserIdAndBuiltInKey(userId, BuiltInCategory.SCHEDULE)
                .orElseThrow();
    }
}
