package com.jaeychoi.omnime.domain.admin.catalog;

import com.jaeychoi.omnime.support.common.DomainException;

/** 카탈로그에 그런 이벤트가 없다. HTTP 404로 매핑된다. 분류 안 된 이벤트는 이름과 수만 본다. */
public class CatalogEventNotFoundException extends DomainException {

    public CatalogEventNotFoundException(String name) {
        super("event is not in the catalog: " + name);
    }
}
