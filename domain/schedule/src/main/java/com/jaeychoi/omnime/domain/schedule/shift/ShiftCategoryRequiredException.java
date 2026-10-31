package com.jaeychoi.omnime.domain.schedule.shift;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 근무 일정을 넣으려는 종류의 성격이 근무가 아니다 — 400 {@code CATEGORY_NOT_SHIFT}. */
public class ShiftCategoryRequiredException extends DomainException {

    public ShiftCategoryRequiredException(UUID categoryId) {
        super("Category is not a shift category: " + categoryId);
    }
}
