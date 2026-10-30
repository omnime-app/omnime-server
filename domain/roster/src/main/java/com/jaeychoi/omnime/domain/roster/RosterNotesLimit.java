package com.jaeychoi.omnime.domain.roster;

import java.util.UUID;

/**
 * 근무표 메모에 적을 수 있는 글자 수 — 근무 일정의 메모로 실리므로 일정 메모 한도와 같은 규칙(모임장의 요금제)이다. 요금제를 도메인이 모르므로
 * {@code app:api}가 채운다.
 */
@FunctionalInterface
public interface RosterNotesLimit {

    int maxNotesFor(UUID ownerId);
}
