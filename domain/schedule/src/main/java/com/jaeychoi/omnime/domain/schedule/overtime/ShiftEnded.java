package com.jaeychoi.omnime.domain.schedule.overtime;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;

/**
 * 물을 때가 된 근무 하나 — 실제 끝(근무 끝 + 근무 뒤로 남긴 연장 예정)이 방금 지났고 아직 묻지도 답하지도 않았다.
 *
 * @param scheduleId 근무 일정
 * @param userId 물을 사람 — 근무 일정의 주인(개인 근무의 주인 · 모임 근무의 배정 멤버)
 * @param personalShiftName 개인 근무면 넣을 때 복사한 시간대 이름("데이"). 모임 근무면 비어 있다 — 근무표에서 읽는다
 * @param teamShift 모임 근무(근무표가 만든 일정)인가
 * @param planned 근무가 끝나기 전에 남긴 연장(연장 예정). 없으면 비어 있다
 */
public record ShiftEnded(
        UUID scheduleId, UUID userId, String personalShiftName, boolean teamShift, ShiftOvertime planned) {}
