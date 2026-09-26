package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

/**
 * 참여 결과. 이미 들어와 있던 사람(소유자 포함)도 성공이다 — 앱은 곧바로 그 일정을 연다.
 *
 * @param joined 이번에 새로 들어왔는가
 * @param role 지금 자리. 이미 멤버였으면 원래 자리 그대로다(링크가 권한을 올려 주지 않는다)
 */
public record AcceptedShareLink(UUID scheduleId, boolean joined, ScheduleRole role) {}
