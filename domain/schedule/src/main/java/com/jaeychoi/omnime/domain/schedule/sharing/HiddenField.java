package com.jaeychoi.omnime.domain.schedule.sharing;

/** 링크로 들어온 사람에게 가릴 수 있는 칸. 가린 칸은 "가렸어요"도 없이 없는 칸처럼 보인다. */
public enum HiddenField {
    /** 메모(설명). */
    MEMO,
    /** 장소 — 계열의 것과 회차마다 바꾼 것 모두. */
    LOCATION,
    /** 하위 작업 — 목록과 진행("2/5") 모두. */
    STEPS
}
