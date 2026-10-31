package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.RecommendCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;

/**
 * 변경이 말한 종류를 사용자의 종류로. 이름이 먼저이고, 분석이 답하는 성격({@code TODO}…)이면 그 성격의 종류를 추천과 같은 규칙으로
 * 고른다.
 */
class ProposalCategoryNamesTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final ProposalCategoryNames names =
            new ProposalCategoryNames(new RecommendCategory(categories, userId -> Map.of()));

    @Test
    void picksTheOnlyCategoryOfTheKindTheAnalysisNamed() {
        ScheduleCategory work = categories.save(category("업무", CategoryType.PLAIN));
        ScheduleCategory todo = categories.save(category("해야 할 것", CategoryType.TODO));

        assertThat(names.categoryNamed(USER_ID, "TODO")).contains(todo.id());
        assertThat(names.categoryNamed(USER_ID, "업무")).as("이름은 그대로 맞춘다").contains(work.id());
    }

    /** 같은 이름의 종류가 있으면 이름이 이긴다. 평범한 일정 성격은 여럿이면 추천과 같이 비운다. */
    @Test
    void preferANameAndLeavesSeveralPlainKindsEmpty() {
        ScheduleCategory named = categories.save(category("todo", CategoryType.PLAIN));
        categories.save(category("업무", CategoryType.PLAIN));
        categories.save(category("해야 할 것", CategoryType.TODO));

        assertThat(names.categoryNamed(USER_ID, "TODO")).contains(named.id());
        assertThat(names.categoryNamed(USER_ID, "PLAIN")).isEmpty();
    }

    /** 평범한 일정 성격도 그 종류가 하나뿐이면 그것이다 — 새 일정 추천과 같은 규칙이다. */
    @Test
    void picksTheOnlyPlainCategory() {
        ScheduleCategory plain = categories.save(category("일정", CategoryType.PLAIN));

        assertThat(names.categoryNamed(USER_ID, "PLAIN")).contains(plain.id());
    }

    /** 근무 종류는 이름으로도 성격으로도 맞추지 않는다 — 일반 일정의 변경은 근무 시간대를 싣지 못한다. */
    @Test
    void neverMatchesAShiftCategory() {
        categories.save(category("근무", CategoryType.SHIFT));
        ScheduleCategory plain = categories.save(category("근무 메모", CategoryType.PLAIN));

        assertThat(names.categoryNamed(USER_ID, "근무")).isEmpty();
        assertThat(names.categoryNamed(USER_ID, "SHIFT")).isEmpty();
        assertThat(names.categoryNamed(USER_ID, "근무 메모")).contains(plain.id());
    }

    private static ScheduleCategory category(String name, CategoryType type) {
        return ScheduleCategory.createUserCategory(USER_ID, name, "#000000", type, 0);
    }
}
