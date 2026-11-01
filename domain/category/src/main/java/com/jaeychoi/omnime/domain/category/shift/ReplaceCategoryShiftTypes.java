package com.jaeychoi.omnime.domain.category.shift;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.category.CategoryNotFoundException;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.shift.InvalidShiftTypeException.Reason;

import lombok.RequiredArgsConstructor;

/**
 * 근무 종류의 근무 시간대를 목록 통째로 저장한다 — 앱의 근무 시간대 화면이 목록을 고친 뒤 한 번에 저장한다. id가 있으면 고치기(지운 것이면
 * 되살리기), 없으면 새로, 빠진 것은 지움 표시다.
 *
 * <p><b>고친 시간대는 앞으로 넣는 근무에만 쓰인다.</b> 이미 넣은 근무는 넣을 때 복사한 약칭·이름·색과 시각을 그대로 갖는다(근무표의
 * "틀을 고쳐도 근무표는 그대로"와 같은 원칙).
 */
@RequiredArgsConstructor
public class ReplaceCategoryShiftTypes {

    /** 종류당 근무 시간대 수. 모임 근무 규칙(RuleBook.MAX_SHIFTS)·앱 RosterShift.maxCount와 같은 값이다. 요금제 값이 아니다. */
    public static final int MAX_SHIFT_TYPES = 6;

    private final ScheduleCategoryRepository categories;
    private final CategoryShiftTypes shiftTypes;

    /**
     * @throws CategoryNotFoundException 내 종류가 아니다
     * @throws CategoryNotShiftException 성격이 근무가 아니다
     * @throws ShiftTypeLimitExceededException 7개 이상이다
     * @throws InvalidShiftTypeException 한 시간대가 규칙을 어겼거나 약칭이 겹친다
     * @throws CategoryShiftTypeNotFoundException id가 이 종류의 것이 아니거나 두 번 왔다
     */
    public List<CategoryShiftType> replace(UUID userId, UUID categoryId, List<ShiftTypeDraft> drafts) {
        ScheduleCategory category = categories
                .findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));
        if (category.type() != CategoryType.SHIFT) {
            throw new CategoryNotShiftException(categoryId);
        }
        if (drafts.size() > MAX_SHIFT_TYPES) {
            throw new ShiftTypeLimitExceededException(MAX_SHIFT_TYPES);
        }
        // 지운 시간대도 이 종류의 것이다 — 같은 id가 다시 오면 되살린다. 상한은 저장 뒤 살아 있을 줄(= 목록) 수로 이미 쟀다.
        Set<UUID> existing = new HashSet<>(shiftTypes.knownIds(categoryId));
        Set<UUID> seenIds = new HashSet<>();
        Set<String> seenCodes = new HashSet<>();
        List<CategoryShiftType> validated = new ArrayList<>(drafts.size());
        for (ShiftTypeDraft draft : drafts) {
            if (draft.id() != null && (!existing.contains(draft.id()) || !seenIds.add(draft.id()))) {
                throw new CategoryShiftTypeNotFoundException(draft.id());
            }
            CategoryShiftType type = draft.toShiftType();
            if (!seenCodes.add(type.code().toUpperCase(Locale.ROOT))) {
                throw new InvalidShiftTypeException(Reason.DUPLICATE_CODE, "duplicate shift type code " + type.code());
            }
            validated.add(type);
        }
        return shiftTypes.replace(categoryId, validated);
    }
}
