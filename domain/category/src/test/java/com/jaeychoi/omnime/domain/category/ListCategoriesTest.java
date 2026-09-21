package com.jaeychoi.omnime.domain.category;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ListCategoriesTest {

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();

    /** 한도에 막힌 사람이 무엇을 지울지 정하는 값이다. 0건이면 지워도 잃을 것이 없다. */
    @Test
    void tellsHowManySchedulesUseEachCategory() {
        UUID userId = UUID.randomUUID();
        ScheduleCategory meeting = categories.save(ScheduleCategory.createBuiltIn(userId, BuiltInCategory.MEETING, 0));
        ScheduleCategory travel =
                categories.save(ScheduleCategory.createUserCategory(userId, "여행", "#1AA6AD", CategoryType.PLAIN, 1));

        ListCategories listCategories = new ListCategories(categories, user -> Map.of(meeting.id(), 12L));

        assertThat(listCategories.list(userId))
                .extracting(entry -> entry.category().id(), CategoryWithUsage::scheduleCount)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(meeting.id(), 12L),
                        org.assertj.core.groups.Tuple.tuple(travel.id(), 0L));
    }

    /** 세는 쪽이 키를 빠뜨려도 화면은 0으로 읽어야 한다. */
    @Test
    void readsAMissingCountAsZero() {
        UUID userId = UUID.randomUUID();
        categories.save(ScheduleCategory.createBuiltIn(userId, BuiltInCategory.PERSONAL, 0));

        ListCategories listCategories = new ListCategories(categories, user -> Map.of());

        assertThat(listCategories.list(userId))
                .singleElement()
                .extracting(CategoryWithUsage::scheduleCount)
                .isEqualTo(0L);
    }
}
