package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

public class CategoryLimitExceededException extends DomainException {

    public CategoryLimitExceededException(UUID userId) {
        super("Category limit exceeded for user: " + userId);
    }
}
