package com.jaeychoi.omnime.domain.team.manage;

import com.jaeychoi.omnime.domain.team.schedule.LeaveOutlook;

/**
 * 나가기 전에 보여 줄 것.
 *
 * @param loneOwner 혼자 남은 모임장이다 — 나가면 모임 삭제와 같다(7일 안에 되살릴 수 있다). 이때 일정 내다보기는 비어 있다
 */
public record LeavePreview(boolean loneOwner, LeaveOutlook outlook) {}
