package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

public class BuiltInCategoryCannotBeDeletedException extends DomainException {

    public BuiltInCategoryCannotBeDeletedException(UUID categoryId) {
        super("Built-in category cannot be deleted: " + categoryId);
    }
}
