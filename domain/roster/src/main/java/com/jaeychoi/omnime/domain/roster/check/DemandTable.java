package com.jaeychoi.omnime.domain.roster.check;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 날마다 칸마다의 필요 인원. 특정 날 인원이 있으면 그것, 없으면 근무 규칙의 평일·주말 숫자(공휴일은 공휴일 인원을 따른다).
 *
 * <p>공휴일은 공휴일 모듈이 아는 날이다(대한민국). 그 해를 모르면 그 해의 공휴일은 평일로 보인다.
 */
final class DemandTable {

    private final RuleBook rules;
    private final Set<LocalDate> holidays;
    private final Map<String, Integer> overrides = new HashMap<>();
    private final List<Slot> slots = new ArrayList<>();

    DemandTable(RuleBook rules, List<DayDemand> dayDemands, Set<LocalDate> holidays) {
        this.rules = rules;
        this.holidays = holidays;
        for (DayDemand demand : dayDemands) {
            overrides.put(key(demand.date(), demand.shiftId(), demand.positionId()), demand.count());
        }
        for (ShiftType shift : rules.shifts()) {
            if (rules.positions().isEmpty()) {
                slots.add(new Slot(shift.id(), null));
            }
            for (Position position : rules.positions()) {
                slots.add(new Slot(shift.id(), position.id()));
            }
        }
    }

    /** 근무 시간대 차례, 그 안에서 포지션 차례. */
    List<Slot> slots() {
        return slots;
    }

    int required(LocalDate date, Slot slot) {
        return required(date, slot.shiftId(), slot.positionId());
    }

    int required(LocalDate date, String shiftId, String positionId) {
        Integer override = overrides.get(key(date, shiftId, positionId));
        if (override != null) {
            return override;
        }
        return rules.baseDemand(date, holidays.contains(date), shiftId, positionId);
    }

    /** 그날 필요한 근무 수 — 모든 칸의 합. */
    int requiredOn(LocalDate date) {
        return slots.stream().mapToInt(slot -> required(date, slot)).sum();
    }

    private static String key(LocalDate date, String shiftId, String positionId) {
        return date + "/" + shiftId + "/" + positionId;
    }
}
