package com.jaeychoi.omnime.domain.assistant;

/**
 * 에이전트의 두뇌 — 대화와 도구 목록을 받아, 답 글이나 "이 도구를 이 값으로 불러 달라"는 부탁을 낸다.
 *
 * <p>모델은 아무것도 실행하지 않는다. 부탁을 실행할지는 {@link AgentRunner}와 도구 관문이 정한다.
 * 어느 업체의 모델인지는 이 포트를 채우는 어댑터만 안다.
 */
public interface AgentModel {
    AgentModelReply next(AgentModelRequest request);
}
