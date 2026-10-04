package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.time.Instant;
import java.util.UUID;

/**
 * 답 현황·기다리는 신청의 한 사람.
 *
 * @param name 닉네임. 익명화된 사람이면 비어 있다
 * @param at 함께하는 사람이면 들어온 때, 기다리는 사람이면 요청·신청한 때, 못 간다고 한 사람이면 답한 때
 */
public record TeamResponder(UUID userId, String name, Instant at) {}
