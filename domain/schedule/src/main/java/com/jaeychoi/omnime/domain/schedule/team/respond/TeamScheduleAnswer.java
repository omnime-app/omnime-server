package com.jaeychoi.omnime.domain.schedule.team.respond;

/** 참여 요청에 대한 답. */
public enum TeamScheduleAnswer {
    /** 참여할게요 — 못 간다고 했거나 답 없이 닫힌 뒤에도 고를 수 있다("참여로 바꾸기"). */
    JOIN,
    /** 못 가요. */
    DECLINE
}
