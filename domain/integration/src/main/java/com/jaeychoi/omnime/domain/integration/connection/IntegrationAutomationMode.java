package com.jaeychoi.omnime.domain.integration.connection;

/**
 * 모임 연동에서 찾은 일정을 어떻게 반영할지. 연동마다 모임장이 고르고 기본은 확인(MANUAL)이다(10/05 정함 Q6) — 모임 사람들에게
 * 참여 요청이 바로 가므로 처음엔 확인이 안전하다.
 *
 * <p>자동이어도 신뢰도가 연동한 사람의 문턱에 못 미치면 확인으로 남는다. 판정은 두 도메인을 함께 아는 {@code app:api}가 한다.
 */
public enum IntegrationAutomationMode {
    /** 확실한 일정은 모임 일정으로 바로 만들고 모든 멤버에게 참여를 요청한다. */
    AUTOMATIC,
    /** 모임의 "AI가 찾은 일정"에 올리고, 멤버가 확인해 모임 일정으로 만든다. */
    MANUAL
}
