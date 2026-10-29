package com.jaeychoi.omnime.domain.roster.publish;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 근무 일정 하나의 내용 — 배정 한 칸을 그 멤버의 캘린더에 둘 모양으로. 시각은 근무 시간대의 벽시계를 근무표의 시간대로 읽은 것이고, 끝이
 * 시작보다 이르면 다음 날 끝난다({@link ShiftType#endOn}). 장소·미리 알림은 근무표에 아직 없어 비운다.
 *
 * @param userId 근무하는 사람 — 일정의 주인
 * @param title "오픈 · 바리스타", 포지션 없는 근무 규칙이면 "오픈"
 */
public record ShiftEntry(
        UUID rosterId,
        UUID teamId,
        UUID userId,
        String title,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        ZoneId timezone) {

    static final String TITLE_SEPARATOR = " · ";

    public static ShiftEntry of(Roster roster, RosterAssignment cell, ZoneId zone) {
        ShiftType shift = roster.rules().shift(cell.shiftId());
        String title = roster.rules()
                .position(cell.positionId())
                .map(Position::name)
                .map(position -> shift.name() + TITLE_SEPARATOR + position)
                .orElse(shift.name());
        return new ShiftEntry(
                roster.id(),
                roster.teamId(),
                cell.userId(),
                title,
                shift.startOn(cell.date()).atZone(zone).toOffsetDateTime(),
                shift.endOn(cell.date()).atZone(zone).toOffsetDateTime(),
                zone);
    }
}
