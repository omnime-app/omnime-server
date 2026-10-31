package com.jaeychoi.omnime.domain.category;

import java.util.Set;

/**
 * 성격을 바꾸면 그 종류의 일정에 무슨 일이 일어나는지.
 *
 * <p>화면이 확인 창에 <b>몇 건인지 세어서</b> 말하려면 이 값이 필요하다. "바꿀까요?"만 물으면
 * 무엇을 잃는지 모른 채 누르게 된다.
 *
 * @param affected 이 종류로 지정한 일정 수
 * @param movesToDescription 메모로 옮겨 적을 단계 수. <b>지우는 것이 아니라 옮기는 것이다</b>
 * @param needsRecurrence 참이면 반복을 먼저 받아야 한다 — 챌린지는 반복이 필수인데 오는 쪽에 없다
 * @param loses 무엇을 잃는지. 화면이 줄줄이 적는 데 쓴다
 */
public record CategoryTypeChangeEffects(
        int affected, int movesToDescription, boolean needsRecurrence, Set<CategoryTypeLoss> loses) {

    /**
     * 이 바꾸기가 막히는지 — <b>일정이 든 종류는 성격을 근무로 바꿀 수 없다</b>({@link ShiftTypeChangeHasSchedulesException}). 그 일정들에는
     * 근무 시간대가 없다. 빈 종류는 바꿀 수 있다. 미리 보기와 바꾸기가 같은 규칙을 쓴다.
     */
    public boolean blocksChangeTo(CategoryType to) {
        return to == CategoryType.SHIFT && affected > 0;
    }

    public static CategoryTypeChangeEffects nothing() {
        return new CategoryTypeChangeEffects(0, 0, false, Set.of());
    }
}
