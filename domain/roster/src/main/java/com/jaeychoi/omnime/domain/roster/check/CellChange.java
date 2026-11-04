package com.jaeychoi.omnime.domain.roster.check;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.MemberDay;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;

/**
 * 게시된 칸에 얹는 바꿈 하나 — 빠지는 칸과 들어오는 칸(근무 바꾸기). 칸은 사람 × 날 × 근무로 맞댄다({@link CellKey}).
 *
 * @param removed 빠지는 칸 — 바꾸기 전 값
 * @param added 들어오는 칸
 */
public record CellChange(List<RosterAssignment> removed, List<RosterAssignment> added) {

    public CellChange {
        removed = List.copyOf(removed);
        added = List.copyOf(added);
    }

    /** 바뀌는 사람 — 빠지거나 들어오는 칸의 주인, 처음 나온 차례. */
    public Set<UUID> members() {
        Set<UUID> members = new LinkedHashSet<>();
        removed.forEach(cell -> members.add(cell.memberId()));
        added.forEach(cell -> members.add(cell.memberId()));
        return members;
    }

    /** 바뀌는 사람 × 날. */
    public Set<MemberDay> days() {
        Set<MemberDay> days = new LinkedHashSet<>();
        removed.forEach(cell -> days.add(new MemberDay(cell.memberId(), cell.date())));
        added.forEach(cell -> days.add(new MemberDay(cell.memberId(), cell.date())));
        return days;
    }

    /** 칸들에 이 바꿈을 얹은 모양 — 빠지는 칸은 열쇠로 지우고 들어오는 칸을 더한다. */
    public List<RosterAssignment> applyTo(List<RosterAssignment> cells) {
        Set<CellKey> gone = removed.stream().map(RosterAssignment::key).collect(Collectors.toSet());
        List<RosterAssignment> next = new ArrayList<>(
                cells.stream().filter(cell -> !gone.contains(cell.key())).toList());
        next.addAll(added);
        return next;
    }

    /** 들어오는 칸에 "조건 무시" 표시를 단 바꿈 — 모임장이 조건을 어기는 바꾸기를 승인했다. */
    public CellChange forced() {
        return new CellChange(
                removed, added.stream().map(cell -> cell.withForced(true)).toList());
    }
}
