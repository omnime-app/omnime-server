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

        assertThat(seeded).hasSize(6);
        assertThat(seeded).allMatch(ScheduleCategory::isBuiltIn);
        assertThat(seeded.stream().map(ScheduleCategory::builtInKey))
                .containsExactly(
                        BuiltInCategory.SCHEDULE,
                        BuiltInCategory.TODO,
                        BuiltInCategory.CHALLENGE,
                        BuiltInCategory.ANNIVERSARY,
                        BuiltInCategory.TRIP,
                        BuiltInCategory.SHIFT);
        assertThat(seeded.stream().map(ScheduleCategory::name)).containsExactly("일정", "할 일", "챌린지", "기념일", "여행", "근무");
        assertThat(seeded.stream().map(ScheduleCategory::color))
                .containsExactly("#6366F2", "#21B273", "#F2941A", "#E85999", "#1AA6AD", "#637387");
        assertThat(seeded.stream().map(ScheduleCategory::type))
                .containsExactly(
                        CategoryType.PLAIN,
                        CategoryType.TODO,
                        CategoryType.CHALLENGE,
                        CategoryType.ANNIVERSARY,
                        CategoryType.ITINERARY,
                        CategoryType.SHIFT);
        assertThat(seeded.stream().map(ScheduleCategory::sortOrder)).containsExactly(0, 1, 2, 3, 4, 5);
    }

    /**
     * 기본 색은 앱 {@code EventCategory.builtIns}와 지금 회원에게 넣은 마이그레이션에 같은 값으로 적힌다. 자리표시자
     * ({@code #??????})나 다른 기본과 같은 색이 그대로 나가지 않게 막는다.
     */
    @Test
    void everyBuiltInHasItsOwnRealHexColor() {
        assertThat(BuiltInCategory.values())
                .extracting(BuiltInCategory::defaultColor)
                .allMatch(color -> color.matches("#[0-9A-F]{6}"))
                .doesNotHaveDuplicates();
    }
}
