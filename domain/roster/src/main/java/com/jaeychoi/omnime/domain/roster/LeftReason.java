package com.jaeychoi.omnime.domain.roster;

/** 근무할 멤버의 줄이 왜 빠진 줄로 남았나 — 앱이 이름을 보일지 가른다(사용자 10-30). */
public enum LeftReason {
    /** 모임을 떠났다(나가기·내보내기·되살릴 때 빠짐·차단으로 떠남·탈퇴) — 이름·사진 없는 "탈퇴한 멤버". */
    TEAM_LEFT,
    /** 게시된 근무표에서 모임장이 뺐다 — 모임에는 그대로라 이름·사진을 보이고 "근무표에서 빠짐" 표시를 단다. */
    REMOVED
}
