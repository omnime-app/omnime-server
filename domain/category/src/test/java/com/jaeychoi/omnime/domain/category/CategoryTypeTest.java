package com.jaeychoi.omnime.domain.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class CategoryTypeTest {

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();

    @Test
    void createsAPlainCategoryWhenTheAppDoesNotSendAType() {
        CreateCategory createCategory = new CreateCategory(categories, user -> 5);

        ScheduleCategory created = createCategory.create(UUID.randomUUID(), new NewCategory("여행", "#1AA6AD", null));

        assertThat(created.type()).isEqualTo(CategoryType.PLAIN);
    }

    @Test
    void keepsTheTypeTheAppChose() {
        CreateCategory createCategory = new CreateCategory(categories, user -> 5);

        ScheduleCategory created =
                createCategory.create(UUID.randomUUID(), new NewCategory("운동", "#1AA6AD", CategoryType.CHALLENGE));

        assertThat(created.type()).isEqualTo(CategoryType.CHALLENGE);
    }

    @Test
    void seedsDeadlineAndTaskAsTodoSoTheFeatureIsNotInvisible() {
        UUID userId = UUID.randomUUID();
        new SeedDefaultCategories(categories).seed(userId);

        assertThat(categories.findAllByUserId(userId))
                .extracting(ScheduleCategory::name, ScheduleCategory::type)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("회의", CategoryType.PLAIN),
                        org.assertj.core.groups.Tuple.tuple("마감", CategoryType.TODO),
                        org.assertj.core.groups.Tuple.tuple("할 일", CategoryType.TODO),
                        org.assertj.core.groups.Tuple.tuple("개인", CategoryType.PLAIN));
    }

    @Test
    void changesTheTypeAndLeavesTheOtherFieldsAlone() {
        UUID userId = UUID.randomUUID();
        ScheduleCategory created = new CreateCategory(categories, user -> 5)
                .create(userId, new NewCategory("운동", "#1AA6AD", CategoryType.PLAIN));

        ScheduleCategory updated = new UpdateCategory(categories)
                .update(userId, created.id(), new CategoryUpdate(null, null, CategoryType.CHALLENGE));

        assertThat(updated.type()).isEqualTo(CategoryType.CHALLENGE);
        assertThat(updated.name()).isEqualTo("운동");
        assertThat(updated.color()).isEqualTo("#1AA6AD");
    }

    @Test
    void leavesTheTypeAloneWhenTheUpdateDoesNotMentionIt() {
        UUID userId = UUID.randomUUID();
        ScheduleCategory created = new CreateCategory(categories, user -> 5)
                .create(userId, new NewCategory("운동", "#1AA6AD", CategoryType.CHALLENGE));

        ScheduleCategory updated =
                new UpdateCategory(categories).update(userId, created.id(), new CategoryUpdate("헬스", null, null));

        assertThat(updated.type()).isEqualTo(CategoryType.CHALLENGE);
        assertThat(updated.name()).isEqualTo("헬스");
    }

    /** 고른 적 없는 넷 때문에 만들 자리가 없으면 "왜 쓰지도 않는 회의 때문에 못 만들지"가 된다. */
    @Test
    void doesNotCountTheSeededFourAgainstTheLimit() {
        UUID userId = UUID.randomUUID();
        new SeedDefaultCategories(categories).seed(userId);
        CreateCategory createCategory = new CreateCategory(categories, user -> 2);

        createCategory.create(userId, new NewCategory("여행", "#1AA6AD", null));
        createCategory.create(userId, new NewCategory("독서", "#E85999", null));

        assertThat(categories.findAllByUserId(userId)).hasSize(6);
        assertThatThrownBy(() -> createCategory.create(userId, new NewCategory("운동", "#21B273", null)))
                .isInstanceOf(CategoryLimitExceededException.class);
    }

    /** 구독이 끝나 한도가 줄어도 이미 만든 것은 그대로 둔다. 새로 만들기만 막는다. */
    @Test
    void keepsWhatIsAlreadyThereWhenTheLimitShrinks() {
        UUID userId = UUID.randomUUID();
        CreateCategory generous = new CreateCategory(categories, user -> 5);
        for (int i = 0; i < 5; i++) {
            generous.create(userId, new NewCategory("cat" + i, "#1AA6AD", null));
        }

        CreateCategory tight = new CreateCategory(categories, user -> 2);

        assertThat(categories.findAllByUserId(userId)).hasSize(5);
        assertThatThrownBy(() -> tight.create(userId, new NewCategory("cat5", "#1AA6AD", null)))
                .isInstanceOf(CategoryLimitExceededException.class);
    }

    /** 가운데를 지운 뒤 다음 생성이 이미 쓰이는 번호를 집으면 DB가 거절한다. */
    @Test
    void fillsTheFirstFreeSlotAfterADeletion() {
        UUID userId = UUID.randomUUID();
        CreateCategory createCategory = new CreateCategory(categories, user -> 5);
        createCategory.create(userId, new NewCategory("하나", "#1AA6AD", null));
        ScheduleCategory second = createCategory.create(userId, new NewCategory("둘", "#E85999", null));
        createCategory.create(userId, new NewCategory("셋", "#21B273", null));

        categories.deleteById(second.id());
        ScheduleCategory refilled = createCategory.create(userId, new NewCategory("넷", "#637387", null));

        assertThat(refilled.sortOrder()).isEqualTo(1);
    }
}
