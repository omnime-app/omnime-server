package com.jaeychoi.omnime.domain.roster.solve;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * 신청 때문에 생긴 부족 한 칸(화면 4-1 ②) — "12월 24일(목) 오픈 바리스타 1명 부족".
 *
 * @param available "안 돼요"가 아니고 그 포지션을 할 수 있는 근무할 멤버 수
 * @param unavailableMemberIds 그 포지션을 할 수 있는데 그날 "안 돼요"를 낸 근무할 멤버 — 다시 묻기의 대상
 */
public record SlotShortage(
        LocalDate date, String shiftId, String positionId, int needed, int available, List<UUID> unavailableMemberIds) {

    public SlotShortage {
        unavailableMemberIds = List.copyOf(unavailableMemberIds);
    }
}
