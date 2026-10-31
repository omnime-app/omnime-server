package com.jaeychoi.omnime.domain.category;

/** 성격을 바꿀 때 화면에서 사라지는 것. */
public enum CategoryTypeLoss {
    /** 반복이 끊긴다. 되돌려도 지난 회차가 살아나지 않아 이 줄은 확인 창 맨 앞에 온다. */
    RECURRENCE,
    /** 하위 단계가 메모로 옮겨진다. 지우는 것이 아니다. */
    STEPS,
    /** 연속 일수가 보이지 않게 된다. <b>기록은 지우지 않는다</b> — 되돌리면 다시 보인다. */
    STREAK,
    /** 체크칸이 사라진다. 해낼 것이 아닌 성격으로 가는 길이다. */
    CHECK,
    /** 여정의 코스가 보이지 않게 된다. <b>지우지 않는다</b> — 다시 여정으로 바꾸면 그대로 보인다. */
    COURSE_HIDDEN,
    /** 근무 약칭이 보이지 않게 된다. <b>지우지 않는다</b> — 다시 근무로 바꾸면 그대로 보인다. */
    SHIFT_HIDDEN
}
