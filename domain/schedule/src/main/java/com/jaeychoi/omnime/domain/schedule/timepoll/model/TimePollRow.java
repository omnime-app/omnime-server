package com.jaeychoi.omnime.domain.schedule.timepoll.model;

/**
 * 모임 화면 "시간 모으는 중" 칸의 한 줄.
 *
 * @param creatorName 만든 사람의 닉네임. 익명화된 사람이면 비어 있다
 * @param myAnswer 내 답 상태
 * @param answeredCount 고른 사람 수("없어요" 포함)
 * @param memberCount 물어본 사람 수(만든 사람 포함)
 */
public record TimePollRow(
        TimePoll poll, String creatorName, TimePollAnswer myAnswer, int answeredCount, int memberCount) {}
