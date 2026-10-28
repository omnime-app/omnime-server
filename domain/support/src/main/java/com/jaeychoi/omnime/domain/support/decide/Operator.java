package com.jaeychoi.omnime.domain.support.decide;

import java.util.Objects;
import java.util.UUID;

/**
 * 운영 채널에서 버튼을 누른 사람 — 짝지은 관리자 계정.
 *
 * @param canOperate 관리자 등급이 운영 쓰기를 할 수 있고 정지되지 않았는가
 */
public record Operator(UUID adminId, String displayName, boolean canOperate) {
    public Operator {
        Objects.requireNonNull(adminId, "adminId");
        Objects.requireNonNull(displayName, "displayName");
    }
}
