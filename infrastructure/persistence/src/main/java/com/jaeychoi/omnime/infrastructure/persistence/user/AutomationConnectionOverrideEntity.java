package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/**
 * 연동 하나에 걸린 자동화 모드 재정의.
 *
 * <p>{@link AutomationSourceOverrideEntity}와 갈라 두는 이유는 <b>가리키는 것이 다르기 때문이다</b> —
 * 그쪽은 "Slack에서 오는 것 전부"이고 이쪽은 "이 워크스페이스에서 오는 것"이다. 한 테이블에 섞으면
 * 복합키에 nullable 컬럼을 끼워야 하는데 Postgres에서 NULL은 유니크를 만들지 못한다.
 *
 * <p>{@code connection_id}의 외래키가 정리까지 해 준다 — 연동을 끊으면 이 재정의도 함께 사라져서,
 * 다시 연동했을 때 옛 설정이 되살아나지 않는다.
 */
@Entity
@Table(name = "automation_connection_overrides")
@IdClass(AutomationConnectionOverrideId.class)
class AutomationConnectionOverrideEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    @Column(name = "connection_id")
    private UUID connectionId;

    @Column(name = "mode", nullable = false)
    private String mode;

    protected AutomationConnectionOverrideEntity() {}

    AutomationConnectionOverrideEntity(UUID userId, UUID connectionId, String mode) {
        this.userId = userId;
        this.connectionId = connectionId;
        this.mode = mode;
    }

    UUID connectionId() {
        return connectionId;
    }

    String mode() {
        return mode;
    }
}
