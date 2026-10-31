package com.jaeychoi.omnime.domain.category.shift;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.CategoryNotFoundException;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.shift.InvalidShiftTypeException.Reason;

/** 근무 시간대 목록 통째 저장 — 근무 종류에만, 최대 6개, 규칙은 모임 근무 시간대와 같다. */
class ReplaceCategoryShiftTypesTest {

    private static final UUID USER = UUID.randomUUID();

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final InMemoryCategoryShiftTypes store = new InMemoryCategoryShiftTypes();
    private final ReplaceCategoryShiftTypes replace = new ReplaceCategoryShiftTypes(categories, store);
    private final ListCategoryShiftTypes list = new ListCategoryShiftTypes(categories, store);

    private final ScheduleCategory shift =
            categories.save(ScheduleCategory.createUserCategory(USER, "근무", "#637387", CategoryType.SHIFT, 0));
    private final ScheduleCategory plain =
            categories.save(ScheduleCategory.createUserCategory(USER, "일정", "#E64545", CategoryType.PLAIN, 1));

    private static ShiftTypeDraft draft(UUID id, String name, String code, String start, String end, int breakMinutes) {
        return new ShiftTypeDraft(
                id, name, code, LocalTime.parse(start), LocalTime.parse(end), breakMinutes, null, "#2563EB");
    }

    @Test
    void createsChangesAndDeletesInOneSave() {
        List<CategoryShiftType> first = replace.replace(
                USER,
                shift.id(),
                List.of(
                        draft(null, "데이", "D", "07:00", "15:00", 60),
                        draft(null, "이브닝", "E", "15:00", "23:00", 30),
                        draft(null, "나이트", "N", "23:00", "07:00", 60)));
        assertThat(first).extracting(CategoryShiftType::code).containsExactly("D", "E", "N");
        assertThat(first).extracting(CategoryShiftType::night).containsExactly(false, false, true);

        UUID dayId = first.get(0).id();
        UUID nightId = first.get(2).id();
        List<CategoryShiftType> second = replace.replace(
                USER,
                shift.id(),
                List.of(
                        draft(nightId, "나이트", "N", "22:00", "06:00", 60),
                        draft(dayId, "주간", "D", "08:00", "16:00", 60),
                        draft(null, "오픈", "O", "06:00", "12:00", 0)));

        assertThat(second).extracting(CategoryShiftType::code).containsExactly("N", "D", "O");
        assertThat(second.get(0).id()).isEqualTo(nightId);
        assertThat(second.get(0).start()).isEqualTo(LocalTime.of(22, 0));
        assertThat(second.get(1).name()).isEqualTo("주간");
        assertThat(list.list(USER, shift.id())).isEqualTo(second);
    }

    @Test
    void holdsAtMostSixShiftTypes() {
        List<ShiftTypeDraft> six = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            six.add(draft(null, "근무" + i, "S" + i, String.format("%02d:00", i), String.format("%02d:00", i + 8), 0));
        }
        assertThat(replace.replace(USER, shift.id(), six)).hasSize(6);

        List<ShiftTypeDraft> seven = new ArrayList<>(six);
        seven.add(draft(null, "근무6", "S6", "10:00", "18:00", 0));
        assertThatThrownBy(() -> replace.replace(USER, shift.id(), seven))
                .isInstanceOfSatisfying(ShiftTypeLimitExceededException.class, e -> assertThat(e.limit())
                        .isEqualTo(6));
        assertThat(store.findByCategoryId(shift.id())).hasSize(6);
    }

    @Test
    void refusesShiftTypesOnACategoryThatIsNotAShiftCategory() {
        assertThatThrownBy(
                        () -> replace.replace(USER, plain.id(), List.of(draft(null, "데이", "D", "07:00", "15:00", 0))))
                .isInstanceOf(CategoryNotShiftException.class);
        assertThat(list.list(USER, plain.id())).as("근무가 아닌 종류는 빈 목록").isEmpty();
    }

    @Test
    void refusesSomeoneElsesCategory() {
        assertThatThrownBy(() -> replace.replace(UUID.randomUUID(), shift.id(), List.of()))
                .isInstanceOf(CategoryNotFoundException.class);
        assertThatThrownBy(() -> list.list(UUID.randomUUID(), shift.id()))
                .isInstanceOf(CategoryNotFoundException.class);
    }

    @Test
    void appliesTheSameRulesAsATeamShift() {
        assertReason(draft(null, "데이", "D", "07:00", "07:00", 0), Reason.INVALID_TIME);
        assertReason(draft(null, "데이", "D", "07:00", "15:00", 480), Reason.INVALID_BREAK);
        assertReason(draft(null, " ", "D", "07:00", "15:00", 0), Reason.INVALID_NAME);
        assertReason(draft(null, "가".repeat(21), "D", "07:00", "15:00", 0), Reason.INVALID_NAME);
        assertReason(draft(null, "데이", "DAYS", "07:00", "15:00", 0), Reason.INVALID_CODE);
        assertReason(
                new ShiftTypeDraft(null, "데이", "D", LocalTime.of(7, 0), LocalTime.of(15, 0), 0, null, "x".repeat(17)),
                Reason.INVALID_COLOR);
        assertThatThrownBy(() -> replace.replace(
                        USER,
                        shift.id(),
                        List.of(
                                draft(null, "데이", "D", "07:00", "15:00", 0),
                                draft(null, "주간", "d", "08:00", "16:00", 0))))
                .isInstanceOfSatisfying(InvalidShiftTypeException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.DUPLICATE_CODE));
    }

    @Test
    void refusesAnIdThatIsNotThisCategorysShiftType() {
        assertThatThrownBy(() -> replace.replace(
                        USER, shift.id(), List.of(draft(UUID.randomUUID(), "데이", "D", "07:00", "15:00", 0))))
                .isInstanceOf(CategoryShiftTypeNotFoundException.class);
    }

    @Test
    void keepsTheShiftTypesOfACategoryChangedAwayFromShiftHidden() {
        replace.replace(USER, shift.id(), List.of(draft(null, "데이", "D", "07:00", "15:00", 0)));
        categories.save(new ScheduleCategory(
                shift.id(), USER, shift.name(), shift.color(), CategoryType.PLAIN, null, shift.sortOrder()));

        assertThat(list.list(USER, shift.id())).isEmpty();
        assertThat(store.findByCategoryId(shift.id())).as("지우지 않고 숨긴다").hasSize(1);
    }

    private void assertReason(ShiftTypeDraft draft, Reason reason) {
        assertThatThrownBy(() -> replace.replace(USER, shift.id(), List.of(draft)))
                .isInstanceOfSatisfying(InvalidShiftTypeException.class, e -> assertThat(e.reason())
                        .isEqualTo(reason));
    }
}
