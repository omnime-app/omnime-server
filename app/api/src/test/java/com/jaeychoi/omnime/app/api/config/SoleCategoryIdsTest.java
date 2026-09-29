package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;

/** 자동으로 넣을 종류는 그 성격의 종류가 꼭 하나일 때만이다. 여럿이면 이름·쓰임으로 고르지 않고 비운다. */
class SoleCategoryIdsTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final SoleCategoryIds sole = new SoleCategoryIds(categories);

    @Test
    void givesTheOnlyCategoryOfTheKindIncludingPlain() {
        ScheduleCategory plain = save("일정", CategoryType.PLAIN);
        ScheduleCategory todo = save("할 일", CategoryType.TODO);
        ScheduleCategory trip = save("여행", CategoryType.ITINERARY);

        assertThat(sole.soleFor(USER_ID, DraftCategoryKind.PLAIN)).contains(plain.id());
        assertThat(sole.soleFor(USER_ID, DraftCategoryKind.TODO)).contains(todo.id());
        assertThat(sole.soleFor(USER_ID, DraftCategoryKind.ITINERARY)).contains(trip.id());
        assertThat(sole.soleFor(USER_ID, null)).as("모르는 성격은 일반이다").contains(plain.id());
    }

    @Test
    void givesNothingWhenTheKindHasNoneOrSeveral() {
        save("공부", CategoryType.CHALLENGE);
        save("운동", CategoryType.CHALLENGE);

        assertThat(sole.soleFor(USER_ID, DraftCategoryKind.CHALLENGE)).isEmpty();
        assertThat(sole.soleFor(USER_ID, DraftCategoryKind.ANNIVERSARY)).isEmpty();
    }

    @Test
    void readsOnlyTheUsersOwnCategories() {
        categories.save(
                ScheduleCategory.createUserCategory(UUID.randomUUID(), "남의 것", "#000000", CategoryType.TODO, 0));

        assertThat(sole.soleFor(USER_ID, DraftCategoryKind.TODO)).isEmpty();
    }

    private ScheduleCategory save(String name, CategoryType type) {
        return categories.save(ScheduleCategory.createUserCategory(USER_ID, name, "#6366F2", type, 0));
    }
}
