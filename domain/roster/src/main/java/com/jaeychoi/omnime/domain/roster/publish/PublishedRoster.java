package com.jaeychoi.omnime.domain.roster.publish;

import com.jaeychoi.omnime.domain.roster.Roster;

/**
 * 게시 한 번의 결과.
 *
 * @param roster 게시한 뒤의 근무표
 * @param openWarnings 게시할 때 남아 있던 허용되지 않은 경고 수(확인을 받았다)
 * @param created 새로 만든 근무 일정 수
 * @param updated 이름을 고친 근무 일정 수
 * @param removed 지운 근무 일정 수
 * @param notified 알림을 보낼 사람 수
 */
public record PublishedRoster(Roster roster, int openWarnings, int created, int updated, int removed, int notified) {}
