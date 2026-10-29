package com.jaeychoi.omnime.domain.roster.template;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.support.common.UuidV7;

/** 근무 규칙(틀) — 모임에 여럿 저장해 두고 근무표를 만들 때 고른다(Q2-2). 고치면 다음 근무표부터 쓰인다. */
public record RosterTemplate(
        UUID id, UUID teamId, String name, RuleBook body, UUID createdBy, Instant createdAt, Instant updatedAt) {

    public static final int MAX_NAME_LENGTH = 30;

    public static RosterTemplate create(UUID teamId, UUID createdBy, String name, RuleBook body, Instant now) {
        return new RosterTemplate(UuidV7.generate(), teamId, acceptedName(name), body, createdBy, now, now);
    }

    public RosterTemplate edited(String newName, RuleBook newBody, Instant now) {
        return new RosterTemplate(id, teamId, acceptedName(newName), newBody, createdBy, createdAt, now);
    }

    private static String acceptedName(String name) {
        String stripped = name == null ? "" : name.strip();
        if (stripped.isEmpty()) {
            throw new InvalidRosterException(Reason.NAME_BLANK, "template name is blank");
        }
        if (stripped.codePointCount(0, stripped.length()) > MAX_NAME_LENGTH) {
            throw new InvalidRosterException(Reason.NAME_TOO_LONG, "template name is too long");
        }
        return stripped;
    }
}
