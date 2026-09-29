package com.jaeychoi.omnime.domain.category;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 추천은 <b>확신이 설 때만</b> 한다. 빗나간 추천은 없는 추천보다 나쁘다 — 사용자는 왜 그것이 골라져
 * 있는지 알 수 없다.
 */
class RecommendCategoryTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final Map<UUID, Long> counts = new HashMap<>();
    private final RecommendCategory recommend = new RecommendCategory(categories, userId -> counts);

    /** 성격으로 거르고 나면 대부분 하나만 남는다. 무료 요금제의 기본 넷은 전부 PLAIN·TODO다. */
    @Test
    void picksTheOnlyCategoryOfThatKind() {
        ScheduleCategory exercise = save("운동", CategoryType.CHALLENGE);
        save("회의", CategoryType.PLAIN);

        assertThat(recommend.of(USER_ID, CategoryType.CHALLENGE, List.of("내일부터 러닝 시작")))
                .contains(exercise);
    }

    /** 이름이 글에 그대로 나오면 가장 굳은 신호다. */
    @Test
    void aNameSpelledOutInTheInputWins() {
        save("운동", CategoryType.CHALLENGE);
        ScheduleCategory reading = save("독서", CategoryType.CHALLENGE);
        counts.put(categories.findAllByUserId(USER_ID).getFirst().id(), 50L);

        assertThat(recommend.of(USER_ID, CategoryType.CHALLENGE, List.of("독서 매일 30분씩 하기")))
                .as("많이 쓰는 것보다 이름이 나온 것이 먼저다")
                .contains(reading);
    }

    /** "운동"과 "아침 운동"이 둘 다 걸리면 더 많이 맞춘 쪽이 사용자가 말한 것이다. */
    @Test
    void theLongerNameWinsWhenBothAppear() {
        save("운동", CategoryType.CHALLENGE);
        ScheduleCategory morning = save("아침 운동", CategoryType.CHALLENGE);

        assertThat(recommend.of(USER_ID, CategoryType.CHALLENGE, List.of("아침 운동 매일 하기")))
                .contains(morning);
    }

    /** "일"·"밥" 같은 이름은 아무 문장에나 걸려 맞은 것인지 스친 것인지 가릴 수 없다. */
    @Test
    void aOneLetterNameIsNotASignal() {
        save("밥", CategoryType.CHALLENGE);
        save("운동", CategoryType.CHALLENGE);

        assertThat(recommend.of(USER_ID, CategoryType.CHALLENGE, List.of("밥 먹고 산책하기")))
                .as("한 글자 이름이 걸려도 그것으로 고르지 않는다")
                .isEmpty();
    }

    /** 이름이 안 나오고 후보가 여럿이면 많이 쓰는 것으로 기운다. */
    @Test
    void fallsBackToTheMostUsedCategory() {
        ScheduleCategory exercise = save("운동", CategoryType.CHALLENGE);
        ScheduleCategory reading = save("독서", CategoryType.CHALLENGE);
        counts.put(exercise.id(), 12L);
        counts.put(reading.id(), 3L);

        assertThat(recommend.of(USER_ID, CategoryType.CHALLENGE, List.of("매일 아침 스트레칭")))
                .contains(exercise);
    }

    /** 동점을 정렬 순서로 깨면 사용자가 알 수 없는 근거로 하나가 뽑힌다. 그건 추천이 아니다. */
    @Test
    void leavesItEmptyWhenTwoAreUsedEqually() {
        ScheduleCategory exercise = save("운동", CategoryType.CHALLENGE);
        ScheduleCategory reading = save("독서", CategoryType.CHALLENGE);
        counts.put(exercise.id(), 5L);
        counts.put(reading.id(), 5L);

        assertThat(recommend.of(USER_ID, CategoryType.CHALLENGE, List.of("매일 아침 스트레칭")))
                .isEmpty();
    }

    /** 아무도 안 쓴 후보 둘 중에서 고를 근거는 없다. */
    @Test
    void leavesItEmptyWhenNeitherHasBeenUsed() {
        save("운동", CategoryType.CHALLENGE);
        save("독서", CategoryType.CHALLENGE);

        assertThat(recommend.of(USER_ID, CategoryType.CHALLENGE, List.of("매일 아침 스트레칭")))
                .isEmpty();
    }

    /** 일반 일정도 그 종류가 하나뿐이면 그것이다 — 자동 반영이 그 종류로 넣는 것과 같은 뿌리다(2026-09-29). */
    @Test
    void recommendsTheOnlyPlainCategory() {
        ScheduleCategory meeting = save("회의", CategoryType.PLAIN);
        save("운동", CategoryType.CHALLENGE);

        assertThat(recommend.of(USER_ID, CategoryType.PLAIN, List.of("내일 약속"))).contains(meeting);
    }

    /** 일반 일정이 여럿이면 "특별할 것 없음"이라 고를 근거가 약하다 — 이름이 나오거나 많이 써도 비운다. */
    @Test
    void leavesSeveralPlainCategoriesEmpty() {
        ScheduleCategory meeting = save("회의", CategoryType.PLAIN);
        save("약속", CategoryType.PLAIN);
        counts.put(meeting.id(), 30L);

        assertThat(recommend.of(USER_ID, CategoryType.PLAIN, List.of("내일 회의"))).isEmpty();
    }

    @Test
    void recommendsNothingWhenNoCategoryHasThatKind() {
        save("회의", CategoryType.PLAIN);

        assertThat(recommend.of(USER_ID, CategoryType.ANNIVERSARY, List.of("엄마 생신")))
                .isEmpty();
    }

    /** 근거로 볼 글은 원문만이 아니다 — AI가 지은 제목에만 종류 이름이 남는 경우가 있다. */
    @Test
    void readsEveryTextItIsGiven() {
        ScheduleCategory exercise = save("운동", CategoryType.CHALLENGE);
        save("독서", CategoryType.CHALLENGE);
        counts.put(exercise.id(), 1L);
        counts.put(categories.findAllByUserId(USER_ID).get(1).id(), 99L);

        assertThat(recommend.of(USER_ID, CategoryType.CHALLENGE, java.util.Arrays.asList(null, "", "아침 운동")))
                .as("제목에서 찾은 이름도 많이 쓰는 것보다 먼저다")
                .contains(exercise);
    }

    @Test
    void survivesWithoutAnyTextToReadFrom() {
        ScheduleCategory exercise = save("운동", CategoryType.CHALLENGE);

        Optional<ScheduleCategory> picked = recommend.of(USER_ID, CategoryType.CHALLENGE, null);

        assertThat(picked).contains(exercise);
    }

    /** 변경이 말한 종류 이름(3-3). 성격은 가리지 않고 이름이 같은 것을 고른다. */
    @Test
    void findsTheCategoryTheUserNamedWhateverItsKind() {
        ScheduleCategory exercise = save("운동", CategoryType.CHALLENGE);
        save("회의", CategoryType.PLAIN);

        assertThat(recommend.forUser(USER_ID).named("운동")).contains(exercise);
        assertThat(recommend.forUser(USER_ID).named("  운동 ")).contains(exercise);
    }

    @Test
    void readsANamedCategoryIgnoringCase() {
        ScheduleCategory study = save("Study", CategoryType.PLAIN);

        assertThat(recommend.forUser(USER_ID).named("study")).contains(study);
    }

    /** 추천과 같은 규칙 — 말한 글에 이름이 들어 있으면 그것, 여럿이면 긴 이름. "운동 종류"의 "운동". */
    @Test
    void findsANameInsideWhatWasSaidAndPrefersTheLongerOne() {
        save("운동", CategoryType.CHALLENGE);
        ScheduleCategory morning = save("아침 운동", CategoryType.CHALLENGE);

        assertThat(recommend.forUser(USER_ID).named("아침 운동 카테고리")).contains(morning);
    }

    @Test
    void namesNothingWhenNoCategoryMatches() {
        save("운동", CategoryType.CHALLENGE);
        save("밥", CategoryType.PLAIN);

        assertThat(recommend.forUser(USER_ID).named("수영")).isEmpty();
        assertThat(recommend.forUser(USER_ID).named("밥 먹기"))
                .as("한 글자 이름은 스친 것일 수 있다")
                .isEmpty();
        assertThat(recommend.forUser(USER_ID).named(" ")).isEmpty();
        assertThat(recommend.forUser(USER_ID).named(null)).isEmpty();
    }

    private ScheduleCategory save(String name, CategoryType type) {
        return categories.save(ScheduleCategory.createUserCategory(USER_ID, name, "#6366F2", type, 0));
    }
}
