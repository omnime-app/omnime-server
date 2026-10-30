package com.jaeychoi.omnime.domain.roster.check;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/**
 * 사전 점검(화면 4-1 ①) — 배정하기 전에 숫자로 보이는 부족. 셋 다 <b>필요조건</b>만 본다: 여기서 모자라면 어떻게 짜도 모자라지만,
 * 통과했다고 짤 수 있다는 뜻은 아니다(날 사이 조건은 계산해 봐야 안다).
 *
 * @param weeks 주마다 필요한 근무 수와 멤버들이 할 수 있는 최대 근무 수
 * @param positions 포지션마다 필요 인원과 그 포지션을 할 수 있는 사람
 * @param nights 달마다 필요한 야간 수와 야간을 할 수 있는 사람 × 한 달 최대 야간. 야간 근무가 없으면 비어 있다
 * @param days 신청 때문에 생긴 부족(화면 4-1 ②) — 날마다 칸마다 필요 인원이 "안 돼요"가 아닌 할 수 있는 사람보다 많은 칸. 다음 단계를
 *     막지 않는다({@link #shortage()}에 들지 않는다) — 비워 두고 만들거나 물어보기로 푼다
 */
public record RosterPrecheck(
        List<WeekLoad> weeks, List<PositionLoad> positions, List<NightLoad> nights, List<DayShortage> days) {

    public RosterPrecheck {
        weeks = List.copyOf(weeks);
        positions = List.copyOf(positions);
        nights = List.copyOf(nights);
        days = List.copyOf(days);
    }

    /** 신청을 보지 않는 점검. */
    public RosterPrecheck(List<WeekLoad> weeks, List<PositionLoad> positions, List<NightLoad> nights) {
        this(weeks, positions, nights, List.of());
    }

    /**
     * "12월 24일(목) 오픈 바리스타 1명 부족" — 그날 그 칸에 {@code needed}명이 필요한데 "안 돼요"가 아니고 그 포지션을 할 수 있는 근무할
     * 멤버가 {@code available}명이다.
     */
    public record DayShortage(LocalDate date, String shiftId, String positionId, int needed, int available) {}

    public boolean shortage() {
        return weeks.stream().anyMatch(WeekLoad::shortage)
                || positions.stream().anyMatch(PositionLoad::shortage)
                || nights.stream().anyMatch(NightLoad::shortage);
    }

    /**
     * "한 주에 필요한 근무는 52개인데, 멤버 5명이 한 주 최대 5일씩 일해도 25개예요." 기간이 주 중간에서 시작·끝나면 그 주는 기간 안의
     * 날만 센다.
     */
    public record WeekLoad(LocalDate weekStart, LocalDate from, LocalDate to, int required, int capacity) {

        public boolean shortage() {
            return required > capacity;
        }
    }

    /**
     * @param capableMembers 이 포지션을 할 수 있는 근무할 멤버 수
     * @param peakDate 이 포지션이 가장 많이 필요한 날
     * @param peakDemand 그날 이 포지션 필요 인원(모든 근무의 합)
     * @param peakCapacity 그날 할 수 있는 최대(하루 한 근무면 할 수 있는 사람 수)
     * @param worstWeekStart 할 수 있는 근무 수에 견줘 가장 빠듯한 주
     */
    public record PositionLoad(
            String positionId,
            int capableMembers,
            LocalDate peakDate,
            int peakDemand,
            int peakCapacity,
            LocalDate worstWeekStart,
            int weekRequired,
            int weekCapacity) {

        public boolean shortage() {
            return peakDemand > peakCapacity || weekRequired > weekCapacity;
        }
    }

    /**
     * @param perMemberMax 한 사람이 이 달(기간 안)에 할 수 있는 최대 야간 — 한 달 최대 야간과 기간 안 날 수 중 작은 것
     */
    public record NightLoad(
            YearMonth month,
            LocalDate from,
            LocalDate to,
            int nightsNeeded,
            int nightCapableMembers,
            int perMemberMax,
            int capacity) {

        public boolean shortage() {
            return nightsNeeded > capacity;
        }
    }
}
