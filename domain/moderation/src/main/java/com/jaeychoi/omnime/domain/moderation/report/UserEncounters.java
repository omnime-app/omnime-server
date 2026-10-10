package com.jaeychoi.omnime.domain.moderation.report;

import java.util.UUID;

/**
 * 두 사람이 서비스 안에서 마주친 적이 있나 — 사용자 신고가 "볼 수 있는 사람"인지 가린다. 같은 모임의 멤버, 한쪽 모임에 다른 쪽이 남긴 가입
 * 신청, 한쪽 일정에 다른 쪽이 함께하는 사람·참여 요청·신청으로 있음, 같은 일정 조율의 물어본 사람, 차단 관계 중 하나라도 있으면 마주쳤다.
 */
@FunctionalInterface
public interface UserEncounters {

    boolean met(UUID reporterId, UUID userId);
}
