package com.jaeychoi.omnime.domain.roster.solve;

/**
 * 함께 지킬 수 없는 조건 하나(화면 4-1 ③) — 이름은 서버가 만든 한국어다. 풀어 볼 값({@code suggestedValue})도 서버가 정한다 — 앱은 그 값으로
 * WHAT_IF를 보내고, "만들 수 있어요"면 같은 relax로 대안 다섯을 만든다.
 *
 * @param type 근무 조건 종류({@code ConditionType}) 또는 {@code MEMBER_WEEKLY_MAX}·{@code PAIR_TOGETHER}·{@code PAIR_APART}·
 *     {@code FIXED_CELLS}·{@code CAPABLE_MEMBERS}
 * @param value 그 조건의 값. 값이 없는 조건이면 비어 있다
 * @param relaxable WHAT_IF의 relax로 보낼 수 있는 근무 조건인가(type이 근무 조건 종류)
 * @param suggestedValue 풀어 볼 값("한 달 최대 야간 14 → 16일"). 값이 없는 조건이면 비어 있고 relax의 value를 비워 보내면 그 조건을 끈다.
 *     풀 수 없는 줄(가능한 멤버 수·짝·직접 고친 칸)이면 비어 있다
 */
public record ConflictCondition(String type, Integer value, String label, boolean relaxable, Integer suggestedValue) {

    /** 풀어 볼 수 없는 줄. */
    public ConflictCondition(String type, Integer value, String label) {
        this(type, value, label, false, null);
    }
}
