package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** {@link AutomationConnectionOverrideEntity}의 복합키. */
class AutomationConnectionOverrideId implements Serializable {

    private UUID userId;
    private UUID connectionId;

    protected AutomationConnectionOverrideId() {}

    AutomationConnectionOverrideId(UUID userId, UUID connectionId) {
        this.userId = userId;
        this.connectionId = connectionId;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof AutomationConnectionOverrideId id)) {
            return false;
        }
        return Objects.equals(userId, id.userId) && Objects.equals(connectionId, id.connectionId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, connectionId);
    }
}
