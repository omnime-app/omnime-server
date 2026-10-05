package com.jaeychoi.omnime.domain.integration.connection;

/**
 * 모임 수명 때문에 해제해야 하는 연동의 까닭. 해제 요청이 적힌 순간부터 메시지를 받지 않고 한도·목록에서 빠지며, 제공자 쪽 해제와
 * 줄 지우기는 작업이 한다({@link DisconnectIntegration#completeRequested}).
 */
public enum IntegrationDisconnectReason {
    /** 모임장을 넘겼다 — 남의 메신저 계정으로 계속 읽을 수 없다. 새 모임장이 자기 계정으로 다시 붙인다. */
    OWNER_CHANGED,
    /** 모임이 끝났다(보관이든 삭제 대기든). */
    TEAM_ENDED,
    /** 삭제 대기의 7일이 지나 모임이 완전히 지워진다. */
    TEAM_PURGED
}
