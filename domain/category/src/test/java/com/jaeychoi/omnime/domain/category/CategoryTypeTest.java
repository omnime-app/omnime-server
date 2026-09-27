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

    /**
     * 옛 앱은 여정을 모르는 값이라 기본으로 읽고, 이름·색만 고쳐도 성격을 함께 보낸다. 그 성격을 받으면 여정이
     * 소리 없이 기본이 된다.
     */
    @Test
    void anItineraryKeepsItsTypeWhenAnUpdateSendsAnotherOne() {
        UUID userId = UUID.randomUUID();
        ScheduleCategory created = new CreateCategory(categories, user -> 5)
                .create(userId, new NewCategory("여행", "#1AA6AD", CategoryType.ITINERARY));

        ScheduleCategory updated = new UpdateCategory(categories)
                .update(userId, created.id(), new CategoryUpdate("제주", "#E85999", CategoryType.PLAIN));

        assertThat(updated.type()).isEqualTo(CategoryType.ITINERARY);
        assertThat(updated.name()).isEqualTo("제주");
        assertThat(updated.color()).isEqualTo("#E85999");
    }

    /** 여정으로 가는 것은 막지 않는다. 막는 것은 옛 앱이 여정을 덮어쓰는 한 방향뿐이다. */
    @Test
    void anotherTypeCanStillBeUpdatedToItinerary() {
        UUID userId = UUID.randomUUID();
        ScheduleCategory created = new CreateCategory(categories, user -> 5)
                .create(userId, new NewCategory("여행", "#1AA6AD", CategoryType.PLAIN));

        ScheduleCategory updated = new UpdateCategory(categories)
                .update(userId, created.id(), new CategoryUpdate(null, null, CategoryType.ITINERARY));

        assertThat(updated.type()).isEqualTo(CategoryType.ITINERARY);
    }

    /**
     * 심어 준 넷도 이름·색·성격을 바꿀 수 있어 그 사람의 종류다. 목록에 다섯 줄이 보이는데 더
     * 만들어지면 세는 규칙이 화면과 어긋난다.
     */
    @Test
    void countsTheSeededFourAgainstTheLimit() {
        UUID userId = UUID.randomUUID();
        new SeedDefaultCategories(categories).seed(userId);
        CreateCategory createCategory = new CreateCategory(categories, user -> 5);

        createCategory.create(userId, new NewCategory("여행", "#1AA6AD", null));

        assertThat(categories.findAllByUserId(userId)).hasSize(5);
        assertThatThrownBy(() -> createCategory.create(userId, new NewCategory("독서", "#E85999", null)))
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
