package com.jaeychoi.omnime.domain.admin.feature;

import com.jaeychoi.omnime.support.common.DomainException;

/** 기능 선택에 그런 항목이 없다. HTTP 404로 매핑된다. */
public class BehaviorFeatureNotFoundException extends DomainException {

    public BehaviorFeatureNotFoundException(String key) {
        super("behavior feature not found: " + key);
    }
}
