package com.jaeychoi.omnime.domain.roster.template;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그 모임에 그런 근무 규칙이 없다(404). 지운 것도 이것이다. */
public class RosterTemplateNotFoundException extends DomainException {

    public RosterTemplateNotFoundException(UUID templateId) {
        super("roster template not found: " + templateId);
    }
}
