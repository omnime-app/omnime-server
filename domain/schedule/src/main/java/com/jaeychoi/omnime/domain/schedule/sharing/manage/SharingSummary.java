package com.jaeychoi.omnime.domain.schedule.sharing.manage;

/**
 * 공유 관리 머리의 숫자.
 *
 * @param ownedSchedules 내가 공유 중인 일정 수(함께하는 사람이나 켜진 링크가 있는 것) — 공유 한도가 세는 수와 같다
 * @param receivedSchedules 공유받은 일정 수
 * @param liveLinks 내가 켜 둔 링크 수
 * @param members 내가 공유한 일정에 함께하는 사람 수(일정마다 센 합)
 */
public record SharingSummary(int ownedSchedules, int receivedSchedules, int liveLinks, int members) {}
