package com.jaeychoi.omnime.domain.category.shift;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 성격이 근무가 아닌 종류에 근무 시간대를 두려 했다 — 400 {@code CATEGORY_NOT_SHIFT}. */
public class CategoryNotShiftException extends DomainException {

    public CategoryNotShiftException(UUID categoryId) {
        super("Category is not a shift category: " + categoryId);
    }
}
