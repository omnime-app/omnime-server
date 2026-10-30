package com.jaeychoi.omnime.domain.schedule.team;

import java.util.UUID;

/**
 * 근무 하나에 진행 중인 근무 바꾸기 — 근무 상세의 "바꾸는 중 · 서연의 수락을 기다려요 ›"(근무 바꾸기 서버 설계 7절). 그 요청의 두 사람과 모임장에게만
 * 있다. 근무 바꾸기는 근무표 쪽 일이라 종류·상태는 근무표가 쓰는 이름 그대로 싣고 일정 쪽은 뜻을 보지 않는다.
 *
 * @param kind {@code SWAP}·{@code GIVE}·{@code OPEN_CALL}
 * @param status {@code PENDING_ACCEPT}·{@code PENDING_APPROVAL}
 * @param counterpartId 근무 주인의 상대 — 대신할 사람 찾기를 아직 아무도 맡지 않았으면 비어 있다
 * @param counterpartName 상대의 이름. 보는 사람과 차단 관계면 비어 있다(모임장은 늘 본다)
 */
public record ShiftSwap(UUID id, String kind, String status, UUID counterpartId, String counterpartName) {}
