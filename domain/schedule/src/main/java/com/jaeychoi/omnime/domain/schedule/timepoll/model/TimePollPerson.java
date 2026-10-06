package com.jaeychoi.omnime.domain.schedule.timepoll.model;

import java.util.UUID;

/**
 * 투표에 든 사람 한 명.
 *
 * @param name 닉네임. 익명화된 사람이면 비어 있다
 */
public record TimePollPerson(UUID userId, String name) {}
