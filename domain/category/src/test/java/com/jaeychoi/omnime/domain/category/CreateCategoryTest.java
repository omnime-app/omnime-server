package com.jaeychoi.omnime.domain.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class CreateCategoryTest {

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final CreateCategory createCategory = new CreateCategory(categories, user -> 20);

    @Test
    void createsAUserCategory() {
        UUID userId = UUID.randomUUID();

        ScheduleCategory created = createCategory.create(userId, new NewCategory("스터디", "#1AA6AD", null));

        assertThat(created.name()).isEqualTo("스터디");
        assertThat(created.color()).isEqualTo("#1AA6AD");
        assertThat(created.isBuiltIn()).isFalse();
    }

    @Test
    void storesTheColorInUppercaseWhateverCaseWasGiven() {
        UUID userId = UUID.randomUUID();

        ScheduleCategory created = createCategory.create(userId, new NewCategory("스터디", "#1aa6ad", null));

        assertThat(created.color()).as("같은 색이 두 형태로 남으면 클라이언트가 색을 비교할 수 없다").isEqualTo("#1AA6AD");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"#FFF", "red", "#GGGGGG", "#FFFFFFFF", "FFFFFF", "", " #FFFFFF", "#FFFFFF "})
    void aColorThatIsNotASixDigitHexIsRejected(String color) {
        UUID userId = UUID.randomUUID();

        assertThatThrownBy(() -> createCategory.create(userId, new NewCategory("스터디", color, null)))
                .isInstanceOf(InvalidCategoryColorException.class);
    }

    @Test
    void duplicateNameForTheSameUserIsRejected() {
        UUID userId = UUID.randomUUID();
        createCategory.create(userId, new NewCategory("스터디", "#1AA6AD", null));

        assertThatThrownBy(() -> createCategory.create(userId, new NewCategory("스터디", "#E85999", null)))
                .isInstanceOf(CategoryNameAlreadyExistsException.class);
    }

    @Test
    void sameNameIsAllowedForDifferentUsers() {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        createCategory.create(userId, new NewCategory("스터디", "#1AA6AD", null));

        ScheduleCategory created = createCategory.create(otherUserId, new NewCategory("스터디", "#E85999", null));

        assertThat(created.name()).isEqualTo("스터디");
    }

    @Test
    void exceedingTwentyCategoriesPerUserIsRejected() {
        UUID userId = UUID.randomUUID();
        for (int i = 0; i < 20; i++) {
            createCategory.create(userId, new NewCategory("cat" + i, "#1AA6AD", null));
        }

        assertThatThrownBy(() -> createCategory.create(userId, new NewCategory("cat20", "#1AA6AD", null)))
                .isInstanceOf(CategoryLimitExceededException.class);
    }
}
