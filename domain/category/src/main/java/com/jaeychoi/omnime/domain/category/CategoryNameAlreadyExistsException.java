package com.jaeychoi.omnime.domain.category;

import com.jaeychoi.omnime.support.common.DomainException;

public class CategoryNameAlreadyExistsException extends DomainException {

    public CategoryNameAlreadyExistsException(String name) {
        super("Category name already exists: " + name);
    }
}
