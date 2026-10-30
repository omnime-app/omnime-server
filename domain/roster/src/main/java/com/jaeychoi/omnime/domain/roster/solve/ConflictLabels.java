package com.jaeychoi.omnime.domain.roster.solve;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.check.RosterSheet;
import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.PairKind;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 부딪힌 조건 묶음을 화면 말로 옮긴다(화면 4-1 ③). 필요 인원 묶음은 줄로 세우지 않고 한 줄 설명("12월 나이트를 모두 채울 수 없어요")과 "나이트 가능한
 * 멤버 2명"으로 말한다 — 모임장이 풀 수 있는 것은 근무 조건이고, 필요 인원은 그 근무를 채우려는 것이기 때문이다. 짝은 이름을 싣지 않는다.
 */
final class ConflictLabels {

    private ConflictLabels() {}

    static SolveConflict of(List<ConflictGroup> groups, RosterSheet sheet) {
        RuleBook rules = sheet.rules();
        List<ConflictCondition> conditions = new ArrayList<>();
        Set<String> shifts = new LinkedHashSet<>();
        for (ConflictGroup group : groups) {
            switch (group.kind()) {
                case DEMAND -> shifts.add(group.shiftId());
                case CONDITION -> rules.condition(group.condition())
                        .ifPresent(condition -> conditions.add(conditionOf(condition)));
                case MEMBER_WEEKLY_MAX -> conditions.add(
                        new ConflictCondition("MEMBER_WEEKLY_MAX", null, "멤버별 주간 최대 근무일수"));
                case PAIR -> {
                    Pair pair = rules.pairs().get(group.pairIndex());
                    boolean together = pair.kind() == PairKind.TOGETHER;
                    conditions.add(new ConflictCondition(
                            together ? "PAIR_TOGETHER" : "PAIR_APART", null, together ? "함께 근무 짝" : "따로 근무 짝"));
                }
                case FIXED -> conditions.add(new ConflictCondition("FIXED_CELLS", null, "직접 고친 칸"));
            }
        }
        List<ConflictCondition> lines = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (String shiftId : shifts) {
            ShiftType shift = rules.shift(shiftId);
            names.add(shift.name());
            int capable = (int) sheet.members().stream()
                    .filter(member -> canWork(member, rules, shiftId))
                    .count();
            lines.add(new ConflictCondition("CAPABLE_MEMBERS", capable, shift.name() + " 가능한 멤버 " + capable + "명"));
        }
        lines.addAll(conditions);
        String what = names.isEmpty() ? "근무" : String.join("·", names);
        String summary =
                "아래 조건을 모두 지키면 " + periodOf(sheet.start(), sheet.end()) + " " + objectOf(what) + " 모두 채울 수 없어요.";
        return new SolveConflict(lines, summary);
    }

    static ConflictCondition conditionOf(Condition condition) {
        Integer value = condition.value();
        String label =
                switch (condition.type()) {
                    case WEEKLY_MAX_DAYS -> "주간 최대 근무 " + value + "일";
                    case WEEKLY_MIN_DAYS -> "주간 최소 근무 " + value + "일";
                    case MAX_CONSECUTIVE_DAYS -> "최대 연속 근무일수 " + value + "일";
                    case MIN_REST_HOURS -> "근무 간 최소 휴식 " + value + "시간";
                    case WEEKLY_MAX_HOURS -> "주간 최대 근무 " + value + "시간";
                    case MAX_CONSECUTIVE_NIGHTS -> "최대 연속 야간 근무일수 " + value + "일";
                    case REST_AFTER_NIGHTS -> "야간 근무 후 최소 휴식 " + value + "시간";
                    case MONTHLY_MAX_NIGHTS -> "월간 최대 야간 근무일수 " + value + "일";
                    case NO_NIGHT_OFF_DAY -> "야간→휴무→데이 근무 금지";
                    case ONE_SHIFT_PER_DAY -> "하루 최대 한 근무";
                    case NO_CLOSE_THEN_OPEN -> "마감 다음 날 오픈 근무 금지";
                    case EVEN_WEEKENDS -> "주말 근무 횟수 균등 배분";
                    case EVEN_COUNTS -> "근무 횟수 균등 배분";
                    case CARRY_OVER_COUNTS -> "이전 근무표 반영";
                    case MAX_OFF_WISHES -> "멤버별 ‘휴무 희망’ 최대 횟수 " + value + "일";
                    case MAX_UNAVAILABLE -> "‘안 돼요’ 최대 횟수";
                };
        return new ConflictCondition(condition.type().name(), value, label, true, suggestedValue(condition));
    }

    /**
     * 풀어 볼 값 — 상한이면 올리고 하한·쉬는 시간이면 내린다(화면 4-1 ③ "한 달 최대 야간 14 → 16일"). 값이 없는 조건은 끄는 것이 푸는 것이라
     * 비어 있다. 조건의 범위를 넘지 않고, 더 풀 수 없으면 비어 있다(끄기만 남는다).
     */
    static Integer suggestedValue(Condition condition) {
        ConditionType type = condition.type();
        Integer value = condition.value();
        if (value == null || type.unit() == ConditionType.Unit.NONE) {
            return null;
        }
        int step =
                switch (type) {
                    case MONTHLY_MAX_NIGHTS -> 2;
                    case WEEKLY_MAX_DAYS, MAX_CONSECUTIVE_DAYS, MAX_CONSECUTIVE_NIGHTS -> 1;
                    case WEEKLY_MAX_HOURS -> 4;
                    case WEEKLY_MIN_DAYS, MIN_REST_HOURS -> -1;
                    case REST_AFTER_NIGHTS -> -12;
                    default -> 0;
                };
        if (step == 0) {
            return null;
        }
        int suggested = Math.max(type.min(), Math.min(type.max(), value + step));
        return suggested == value ? null : suggested;
    }

    /** 그 근무에 필요 인원이 있는 포지션 중 하나라도 할 수 있나. */
    private static boolean canWork(RosterMember member, RuleBook rules, String shiftId) {
        if (!rules.hasPositions()) {
            return true;
        }
        return rules.demand().stream()
                .filter(cell -> cell.shiftId().equals(shiftId))
                .anyMatch(cell -> member.canDo(cell.positionId()));
    }

    /** "12월" — 한 달 안이면 달만, 아니면 "12월 1일~1월 15일". */
    static String periodOf(LocalDate start, LocalDate end) {
        if (start.getYear() == end.getYear() && start.getMonth() == end.getMonth()) {
            return start.getMonthValue() + "월";
        }
        return start.getMonthValue() + "월 " + start.getDayOfMonth() + "일~" + end.getMonthValue() + "월 "
                + end.getDayOfMonth() + "일";
    }

    /** 받침이 있으면 "을", 없으면 "를". 한글이 아니면 "을(를)"로 두지 않고 "를"로 쓴다. */
    static String objectOf(String word) {
        char last = word.charAt(word.length() - 1);
        if (last >= 0xAC00 && last <= 0xD7A3) {
            return word + ((last - 0xAC00) % 28 == 0 ? "를" : "을");
        }
        return word + "를";
    }
}
