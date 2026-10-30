package com.jaeychoi.omnime.domain.roster.publish;

/**
 * 게시본에 얹은 바꿈의 결과(근무 바꾸기 반영).
 *
 * @param revision 새 게시 revision
 * @param draftKept 모임장이 다듬던 초안에서 같은 칸을 이미 다르게 고쳐 초안을 그대로 뒀다(W1) — 모임장에게 "근무 바꾸기가 반영됐는데 초안의
 *     같은 칸은 그대로 뒀어요"
 */
public record AppliedChange(int revision, boolean draftKept) {}
