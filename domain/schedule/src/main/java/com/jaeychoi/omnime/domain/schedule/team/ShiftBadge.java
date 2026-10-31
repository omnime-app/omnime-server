package com.jaeychoi.omnime.domain.schedule.team;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;

/**
 * 근무표가 만든 근무의 표시 — 월 보기의 약칭("D")과 상세의 "오픈 · 바리스타". 근무 규칙은 근무표 쪽이 들고 있어 {@link ScheduleShifts}로
 * 읽는다.
 *
 * @param rosterTitle 근무표 이름(풀어 둔 글) — 상세의 "카페팀 · 12월 근무표"
 * @param code 근무 약칭
 * @param name 근무 이름("오픈")
 * @param positionName 포지션 이름. 포지션 없는 근무 규칙이면 비어 있다
 * @param color 근무 규칙에 적힌 색 이름. 서버는 뜻을 보지 않는다
 * @param breakMinutes 근무 규칙의 휴게(분) — 그 근무표에 담긴 근무 규칙의 값
 * @param swap 이 근무에 진행 중인 근무 바꾸기 — 그 요청의 두 사람과 모임장에게만. 없으면 비어 있다
 * @param overtime 보는 사람 자신이 이 근무에 남긴 연장 — 배정된 멤버 본인에게만. 모임장·다른 멤버에게는 비어 있다
 */
public record ShiftBadge(
        UUID rosterId,
        String rosterTitle,
        String code,
        String name,
        String positionName,
        String color,
        int breakMinutes,
        ShiftSwap swap,
        ShiftOvertime overtime) {

    /** 근무표 쪽이 채우는 모양 — 연장은 일정 쪽이 따로 얹는다({@link #withOvertime}). */
    public ShiftBadge(
            UUID rosterId,
            String rosterTitle,
            String code,
            String name,
            String positionName,
            String color,
            int breakMinutes,
            ShiftSwap swap) {
        this(rosterId, rosterTitle, code, name, positionName, color, breakMinutes, swap, null);
    }

    public ShiftBadge withOvertime(ShiftOvertime mine) {
        return new ShiftBadge(rosterId, rosterTitle, code, name, positionName, color, breakMinutes, swap, mine);
    }
}
