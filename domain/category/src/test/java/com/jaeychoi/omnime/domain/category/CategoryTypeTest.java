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

    /** 성격마다 하나를 심는다 — 챌린지·기념일·여정도 처음부터 보여야 있는 줄 안다. */
    @Test
    void seedsOneCategoryPerTypeSoNoTypeIsInvisible() {
        UUID userId = UUID.randomUUID();
        new SeedDefaultCategories(categories).seed(userId);

        assertThat(categories.findAllByUserId(userId))
                .extracting(ScheduleCategory::type)
                .containsExactlyInAnyOrder(CategoryType.values());
    }

    /**
     * 이름·색 고치기는 성격을 바꾸지 못한다 — 성격은 {@link ChangeCategoryType}로만 바뀐다. 근무를 기본으로 읽는 옛 앱이 이름만
     * 고쳐도 근무가 기본이 되던 길이다(개인 근무 서버 설계 Q3).
     */
    @Test
    void renamingAShiftCategoryKeepsItAShift() {
        UUID userId = UUID.randomUUID();
        new SeedDefaultCategories(categories).seed(userId);
        ScheduleCategory shift = categories.findAllByUserId(userId).stream()
                .filter(category -> category.builtInKey() == BuiltInCategory.SHIFT)
                .findFirst()
                .orElseThrow();

        ScheduleCategory renamed =
                new UpdateCategory(categories).update(userId, shift.id(), new CategoryUpdate("편의점 알바", "#E64545"));

        assertThat(renamed.type()).isEqualTo(CategoryType.SHIFT);
        assertThat(renamed.name()).isEqualTo("편의점 알바");
        assertThat(renamed.color()).isEqualTo("#E64545");
    }

    @Test
    void leavesTheTypeAloneWhenTheUpdateDoesNotMentionIt() {
        UUID userId = UUID.randomUUID();
        ScheduleCategory created = new CreateCategory(categories, user -> 5)
                .create(userId, new NewCategory("운동", "#1AA6AD", CategoryType.CHALLENGE));

        ScheduleCategory updated =
                new UpdateCategory(categories).update(userId, created.id(), new CategoryUpdate("헬스", null));

        assertThat(updated.type()).isEqualTo(CategoryType.CHALLENGE);
        assertThat(updated.name()).isEqualTo("헬스");
    }

    /**
     * 심어 준 여섯도 이름·색·성격을 바꿀 수 있어 그 사람의 종류다. 목록에 여덟 줄이 보이는데 더
     * 만들어지면 세는 규칙이 화면과 어긋난다.
     */
    @Test
    void countsTheSeededSixAgainstTheLimit() {
        UUID userId = UUID.randomUUID();
        new SeedDefaultCategories(categories).seed(userId);
        CreateCategory createCategory = new CreateCategory(categories, user -> 8);

        createCategory.create(userId, new NewCategory("운동", "#1AA6AD", null));
        createCategory.create(userId, new NewCategory("공부", "#2C90DB", null));

        assertThat(categories.findAllByUserId(userId)).hasSize(8);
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

    /**
     * Plus 200을 담으려면 자리가 20을 넘어야 한다. 전에는 코드 50·DB 20이라 21번째가 DB 오류로 떨어졌다. 자리 끝까지 채운
     * 다음에는 한도와 상관없이 막는다(DB 제약 0~255와 같은 값).
     */
    @Test
    void handsOutSlotsPastTwentyUpToTheSlotCount() {
        UUID userId = UUID.randomUUID();
        CreateCategory createCategory = new CreateCategory(categories, user -> 1000);
        for (int i = 0; i < CreateCategory.MAX_SORT_SLOTS; i++) {
            createCategory.create(userId, new NewCategory("c" + i, "#1AA6AD", null));
        }

        assertThat(categories.findAllByUserId(userId))
                .extracting(ScheduleCategory::sortOrder)
                .contains(20, 199, CreateCategory.MAX_SORT_SLOTS - 1);
        assertThatThrownBy(() -> createCategory.create(userId, new NewCategory("넘침", "#1AA6AD", null)))
                .isInstanceOf(CategoryLimitExceededException.class);
    }
}
