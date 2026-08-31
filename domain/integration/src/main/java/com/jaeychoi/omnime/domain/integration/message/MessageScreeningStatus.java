package com.jaeychoi.omnime.domain.integration.message;

/**
 * 받아 둔 메시지가 선별의 어느 단계에 있는지. <b>진실은 이 값이다</b> — 큐가 사라져도 이 컬럼만으로
 * 무엇이 남았는지 복구된다.
 */
public enum MessageScreeningStatus {
    /** 저장은 됐고 아직 보지 않았다. 복구 스윕이 다시 싣는 대상이다. */
    PENDING,
    /** 일정 얘기로 보고 해석으로 넘겼다. */
    ACCEPTED,
    /** 일정 얘기가 아니어서 걸렀다. 본문은 지우고 점수만 남는다. */
    REJECTED
}
