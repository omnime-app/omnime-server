package com.jaeychoi.omnime.domain.roster;

import java.time.LocalDate;
import java.util.UUID;

/**
 * 배정 한 칸 — 그 사람이 그날 그 근무를 그 포지션으로 한다. 한 근무 = 한 포지션(Q3).
 *
 * <p><b>조건 무시하고 추가(forced)와 이번만 허용(waived)은 다르다</b>(화면 5절). 조건 무시하고 넣은 칸은 "조건 어김" 표시가 남고 그 어김은
 * 여전히 경고·게시 확인 수에 든다. 경고를 허용됨으로 바꾸는 것은 이번만 허용({@code /assignments/waivers})뿐이다 — 칠하기로는 정할 수
 * 없다.
 *
 * @param memberId 칸의 주인 — 근무 멤버 번호(회원 번호가 아니다, {@link RosterMember})
 * @param positionId 포지션 없는 근무 규칙이면 비어 있다
 * @param waived 이번만 허용 — 이 칸이 든 조건 어김은 "허용됨"으로 보이고 게시 확인 수에서 빠진다
 * @param forced 조건 무시하고 추가 — 칸에 "조건 어김" 표시만 남는다
 */
public record RosterAssignment(
        UUID memberId,
        LocalDate date,
        String shiftId,
        String positionId,
        AssignmentOrigin origin,
        boolean waived,
        boolean forced) {

    /** 조건 무시 표시가 없는 칸. */
    public RosterAssignment(
            UUID memberId, LocalDate date, String shiftId, String positionId, AssignmentOrigin origin, boolean waived) {
        this(memberId, date, shiftId, positionId, origin, waived, false);
    }

    public static RosterAssignment manual(UUID memberId, LocalDate date, String shiftId, String positionId) {
        return new RosterAssignment(memberId, date, shiftId, positionId, AssignmentOrigin.MANUAL, false, false);
    }

    public CellKey key() {
        return new CellKey(memberId, date, shiftId);
    }

    public RosterAssignment withWaived(boolean value) {
        return new RosterAssignment(memberId, date, shiftId, positionId, origin, value, forced);
    }

    public RosterAssignment withForced(boolean value) {
        return new RosterAssignment(memberId, date, shiftId, positionId, origin, waived, value);
    }
}
