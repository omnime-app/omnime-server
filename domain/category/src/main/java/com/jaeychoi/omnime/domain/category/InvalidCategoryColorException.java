package com.jaeychoi.omnime.domain.category;

import com.jaeychoi.omnime.support.common.DomainException;

public class InvalidCategoryColorException extends DomainException {

    public InvalidCategoryColorException(String color) {
        super("Invalid category color, expected #RRGGBB: " + color);
    }
}
