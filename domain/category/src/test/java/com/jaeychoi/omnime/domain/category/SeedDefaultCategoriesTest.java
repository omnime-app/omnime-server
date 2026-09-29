package com.jaeychoi.omnime.domain.category;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class SeedDefaultCategoriesTest {

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final SeedDefaultCategories seedDefaultCategories = new SeedDefaultCategories(categories);

    @Test
    void createsOneBuiltInCategoryPerTypeInOrder() {
        UUID userId = UUID.randomUUID();

        seedDefaultCategories.seed(userId);

        List<ScheduleCategory> seeded = categories.findAllByUserId(userId);

        assertThat(seeded).hasSize(5);
        assertThat(seeded).allMatch(ScheduleCategory::isBuiltIn);
        assertThat(seeded.stream().map(ScheduleCategory::builtInKey))
                .containsExactly(
                        BuiltInCategory.SCHEDULE,
                        BuiltInCategory.TODO,
                        BuiltInCategory.CHALLENGE,
                        BuiltInCategory.ANNIVERSARY,
                        BuiltInCategory.TRIP);
        assertThat(seeded.stream().map(ScheduleCategory::name)).containsExactly("일정", "할 일", "챌린지", "기념일", "여행");
        assertThat(seeded.stream().map(ScheduleCategory::color))
                .containsExactly("#6366F2", "#21B273", "#F2941A", "#E85999", "#1AA6AD");
        assertThat(seeded.stream().map(ScheduleCategory::type))
                .containsExactly(
                        CategoryType.PLAIN,
                        CategoryType.TODO,
                        CategoryType.CHALLENGE,
                        CategoryType.ANNIVERSARY,
                        CategoryType.ITINERARY);
    }
}
