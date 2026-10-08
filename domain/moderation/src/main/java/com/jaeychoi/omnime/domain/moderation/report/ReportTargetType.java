package com.jaeychoi.omnime.domain.moderation.report;

/** 무엇을 신고하나(기획 2026-10-08 Q2 — 다른 사람이 쓴 글이 보이는 자리 전부). */
public enum ReportTargetType {
    /** 모임(이름·설명·사진). */
    TEAM,
    /** 사용자(닉네임·프로필 사진). */
    USER,
    /** 모임 일정(제목·메모·장소). 공유 일정도 여기로 온다. */
    TEAM_SCHEDULE,
    /** 일정 조율(제목·장소·메모). */
    TIME_POLL
}
