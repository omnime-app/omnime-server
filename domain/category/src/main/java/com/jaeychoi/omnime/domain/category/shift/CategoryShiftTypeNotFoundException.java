package com.jaeychoi.omnime.domain.category.shift;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 고치려는 근무 시간대 id가 이 종류의 것이 아니다(없거나 다른 종류의 것, 또는 한 목록에 두 번) — 400 {@code SHIFT_TYPE_NOT_FOUND}.
 */
public class CategoryShiftTypeNotFoundException extends DomainException {

    public CategoryShiftTypeNotFoundException(UUID shiftTypeId) {
        super("Shift type not found in this category: " + shiftTypeId);
    }
}
