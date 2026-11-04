package com.jaeychoi.omnime.domain.roster.manage;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * 칠하기 한 칸(사람 × 날)을 통째로 바꾸는 입력. {@code shifts}가 비면 그날 쉰다.
 *
 * @param userId 칸 주인의 회원 번호(앱이 보내는 값) — 근무 멤버 번호로는 {@link AssignRosterShifts}가 옮긴다
 * @param shifts 그날의 근무들. 하루 한 근무가 켜져 있어도 둘을 받는다 — 어기면 경고로 보인다
 */
public record DayChange(UUID userId, LocalDate date, List<ShiftChoice> shifts) {

    public DayChange {
        shifts = List.copyOf(shifts == null ? List.of() : shifts);
    }

    /** @param forced 조건 무시하고 추가로 넣는 칸 — "조건 어김" 표시만 남고 경고는 그대로다 */
    public record ShiftChoice(String shiftId, String positionId, boolean forced) {}
}
