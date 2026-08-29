package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * id가 없거나, 있지만 다른 사용자 소유인 경우다. 둘을 구분해서 노출하지 않는다 — 403 대신 404다
 * ({@code ScheduleNotFoundException} 참고).
 */
public class CategoryNotFoundException extends DomainException {

    public CategoryNotFoundException(UUID categoryId) {
        super("Category not found: " + categoryId);
    }
}
