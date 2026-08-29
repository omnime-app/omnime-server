package com.jaeychoi.omnime.domain.category;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class SeedDefaultCategoriesTest {

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final SeedDefaultCategories seedDefaultCategories = new SeedDefaultCategories(categories);

    @Test
    void createsTheFourBuiltInCategoriesInOrder() {
        UUID userId = UUID.randomUUID();

        seedDefaultCategories.seed(userId);

        List<ScheduleCategory> seeded = categories.findAllByUserId(userId);

        assertThat(seeded).hasSize(4);
        assertThat(seeded).allMatch(ScheduleCategory::isBuiltIn);
        assertThat(seeded.stream().map(ScheduleCategory::builtInKey))
                .containsExactly(
                        BuiltInCategory.MEETING,
                        BuiltInCategory.DEADLINE,
                        BuiltInCategory.TASK,
                        BuiltInCategory.PERSONAL);
        assertThat(seeded.stream().map(ScheduleCategory::name)).containsExactly("회의", "마감", "할 일", "개인");
        assertThat(seeded.stream().map(ScheduleCategory::color))
                .containsExactly("#6366F2", "#F2941A", "#21B273", "#637387");
    }
}
