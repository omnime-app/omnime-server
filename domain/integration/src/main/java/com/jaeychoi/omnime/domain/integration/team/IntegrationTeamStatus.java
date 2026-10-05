package com.jaeychoi.omnime.domain.integration.team;

/** 모임의 상태. 모임 모듈의 상태와 같은 세 값이고 {@code app:api}가 옮긴다. */
public enum IntegrationTeamStatus {
    ACTIVE,
    ARCHIVED,
    PENDING_DELETE
}
