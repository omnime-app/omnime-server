package com.jaeychoi.omnime.domain.roster.publish;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 근무 일정 하나의 내용 — 배정 한 칸을 그 멤버의 캘린더에 둘 모양으로. 시각은 근무 시간대의 벽시계를 근무표의 시간대로 읽은 것이고, 끝이
 * 시작보다 이르면 다음 날 끝난다({@link ShiftType#endOn}). 장소·메모·미리 알림은 근무표의 것이다({@link Roster#details}).
 *
 * @param userId 근무하는 사람의 회원 번호 — 일정의 주인
 * @param title "오픈 · 바리스타", 포지션 없는 근무 규칙이면 "오픈"
 * @param location 근무표의 장소. 없으면 비어 있다
 * @param notes 근무표의 메모 — 일정 메모로 실린다
 * @param reminderMinutesBefore 근무표의 미리 알림
 */
public record ShiftEntry(
        UUID rosterId,
        UUID teamId,
        UUID userId,
        String title,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        ZoneId timezone,
        String location,
        String notes,
        List<Integer> reminderMinutesBefore) {

    public ShiftEntry {
        reminderMinutesBefore = List.copyOf(reminderMinutesBefore == null ? List.of() : reminderMinutesBefore);
    }

    static final String TITLE_SEPARATOR = " · ";

    /**
     * 칸 하나의 근무 일정.
     *
     * @param ownerId 칸 주인의 회원 번호 — 일정은 회원의 캘린더에 든다(칸의 근무 멤버 번호가 아니다)
     */
    public static ShiftEntry of(Roster roster, RosterAssignment cell, UUID ownerId, ZoneId zone) {
        if (ownerId == null) {
            throw new IllegalArgumentException("a shift schedule needs the account that works it");
        }
        ShiftType shift = roster.rules().shift(cell.shiftId());
        String title = roster.rules()
                .position(cell.positionId())
                .map(Position::name)
                .map(position -> shift.name() + TITLE_SEPARATOR + position)
                .orElse(shift.name());
        return new ShiftEntry(
                roster.id(),
                roster.teamId(),
                ownerId,
                title,
                shift.startOn(cell.date()).atZone(zone).toOffsetDateTime(),
                shift.endOn(cell.date()).atZone(zone).toOffsetDateTime(),
                zone,
                roster.details().location(),
                roster.details().notes(),
                roster.details().reminderMinutesBefore());
    }
}
