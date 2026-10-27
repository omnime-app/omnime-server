package com.jaeychoi.omnime.domain.interpretation.ai;

/**
 * 제안이 된 일의 원문과 그것을 낸 자리 — 제안의 기록({@link com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace})에
 * 그대로 남는다.
 *
 * @param json 제안 규칙이 읽는 모양({@code {"events":[...]}})
 * @param model 낸 모델(에이전트 길은 {@code agent})
 * @param promptVersion 어느 에이전트·지시문 판이 냈는지
 */
public record AgentReading(String json, String model, String promptVersion) {}
