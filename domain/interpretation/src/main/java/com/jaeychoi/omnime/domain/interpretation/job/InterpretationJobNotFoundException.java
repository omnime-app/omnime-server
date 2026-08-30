package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 다른 사용자의 잡을 조회한 경우도 이것이다. 존재 여부를 알려 주지 않는다. */
public class InterpretationJobNotFoundException extends DomainException {

    public InterpretationJobNotFoundException(UUID id) {
        super("Interpretation job not found: " + id);
    }
}
