package com.jaeychoi.omnime.domain.roster.check;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.RosterAssignment;

/**
 * 반드시 지킬 조건 하나를 어긴 자리 — 누가, 언제, 어느 칸으로. "민지 7일 연속 근무 — 최대 5일"이면 {@code limit=5}, {@code actual=7}.
 *
 * <p><b>든 칸 중 하나라도 허용(waived)이면 허용됨이다.</b> "이번만 허용"·"조건 무시하고 추가"는 칸에 표시가 남고, 그 칸이 일으킨 어김은
 * 회색으로 보이며 게시 때 다시 묻지 않는다.
 *
 * @param dates 어긴 날. 한 주 최소처럼 근무가 모자란 어김이면 그 주의 날들이다
 * @param limit 조건의 값(일·시간). 값이 없는 조건이면 비어 있다
 * @param actual 실제 값. 시간은 넘는 쪽은 올리고 모자라는 쪽은 내려 정수로 적는다
 */
public record ConditionViolation(
        ViolationKind kind,
        List<UUID> memberIds,
        List<LocalDate> dates,
        Integer limit,
        Integer actual,
        List<RosterAssignment> cells,
        boolean waived) {

    public ConditionViolation {
        memberIds = List.copyOf(memberIds);
        dates = List.copyOf(dates);
        cells = List.copyOf(cells);
    }

    static ConditionViolation of(
            ViolationKind kind, List<UUID> memberIds, List<RosterAssignment> cells, Integer limit, Integer actual) {
        List<LocalDate> dates =
                cells.stream().map(RosterAssignment::date).distinct().sorted().toList();
        return withDates(kind, memberIds, dates, cells, limit, actual);
    }

    static ConditionViolation withDates(
            ViolationKind kind,
            List<UUID> memberIds,
            List<LocalDate> dates,
            List<RosterAssignment> cells,
            Integer limit,
            Integer actual) {
        return new ConditionViolation(
                kind, memberIds, dates, limit, actual, cells, cells.stream().anyMatch(RosterAssignment::waived));
    }

    public LocalDate firstDate() {
        return dates.isEmpty() ? LocalDate.MIN : dates.getFirst();
    }

    /** 같은 어김인지 — 종류·사람·날이 같으면 같다. 칸을 더해 연속이 늘면 날이 달라져 새 어김이 된다. */
    Key key() {
        return new Key(kind, List.copyOf(memberIds), dates);
    }

    record Key(ViolationKind kind, List<UUID> memberIds, List<LocalDate> dates) {}
}
