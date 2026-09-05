package com.jaeychoi.omnime.domain.admin.notice;

import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 공지를 지운다. <b>되돌릴 수 없으므로 기록이 남는 것이 특히 중요하다</b> — 지워진 뒤에는 그 글이
 * 있었다는 사실을 이 로그 말고는 말할 자리가 없다.
 *
 * <p>없는 것을 지워 달라고 하면 404다. 조용히 성공으로 답하면 운영자는 지웠다고 믿는데 화면에는
 * 그대로 남아 있는 상태가 생긴다 — 밀어서 지우는 손짓이 있는 앱 화면과 달리 여기는 되돌리기가 없다.
 */
@RequiredArgsConstructor
public class DeleteNotice {

    private final AdminNoticeRepository notices;
    private final RecordAdminAction audit;

    public void delete(UUID adminId, UUID noticeId, String ip) {
        if (!notices.deleteById(noticeId)) {
            throw new AdminNoticeNotFoundException(noticeId);
        }
        audit.record(adminId, AdminAuditAction.DELETE_NOTICE, "notice", noticeId, ip);
    }
}
