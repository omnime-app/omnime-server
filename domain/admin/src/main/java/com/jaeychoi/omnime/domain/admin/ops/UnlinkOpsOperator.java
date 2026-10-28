package com.jaeychoi.omnime.domain.admin.ops;

import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 관리자의 운영 채널 짝을 푼다(OPERATOR 이상). 그 뒤 그 운영 채널 사용자의 버튼은 아무것도 하지 않는다. 등급·상태를 보지 않는다 — 정지되거나
 * 강등된 관리자의 짝도 풀 수 있어야 한다. 감사 로그 {@code UNLINK_OPS_OPERATOR}(detail에 풀어낸 운영 채널 사용자 id).
 */
@RequiredArgsConstructor
public class UnlinkOpsOperator {

    private final OpsOperatorLinks links;
    private final RecordAdminAction audit;

    /** @throws OpsOperatorNotLinkedException 짝이 없다(404) — 금칙어 빼기처럼, 없는 것을 빼면 404다 */
    @Transactional
    public void unlink(UUID actorId, UUID adminId, String ip) {
        String removed = links.unlink(adminId).orElseThrow(() -> new OpsOperatorNotLinkedException(adminId));
        audit.record(
                actorId,
                AdminAuditAction.UNLINK_OPS_OPERATOR,
                LinkOpsOperator.TARGET_TYPE,
                adminId,
                ip,
                "channelUserRef=" + removed);
    }
}
