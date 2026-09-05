package com.jaeychoi.omnime.domain.admin.notice;

import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.RequiredArgsConstructor;

/**
 * 공지를 쓴다. <b>사용자 전체에게 나가는 글이라 누가 썼는지 남긴다.</b>
 *
 * <p>발행 시각을 앞으로 두면 그때까지 사용자에게 보이지 않는다. 예약 발행을 위한 별도 상태나 워커를
 * 두지 않는 이유가 그것이다 — 사용자용 조회가 이미 {@code publishedAt <= now}만 주므로, 시각 하나가
 * 곧 예약이다.
 */
@RequiredArgsConstructor
public class WriteNotice {

    private final AdminNoticeRepository notices;
    private final RecordAdminAction audit;

    public AdminNoticeDetail write(UUID adminId, NoticeDraft draft, String ip) {
        AdminNoticeDetail written = notices.insert(UuidV7.generate(), draft);
        audit.record(adminId, AdminAuditAction.PUBLISH_NOTICE, "notice", written.id(), ip);
        return written;
    }
}
