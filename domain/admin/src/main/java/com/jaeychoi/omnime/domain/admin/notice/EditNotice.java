package com.jaeychoi.omnime.domain.admin.notice;

import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 공지를 고친다. <b>고친 것도 남긴다</b> — 사용자가 이미 읽은 글이 바뀔 수 있고, 그때 무엇이 언제
 * 바뀌었는지는 쓴 기록만으로는 답할 수 없다.
 */
@RequiredArgsConstructor
public class EditNotice {

    private final AdminNoticeRepository notices;
    private final RecordAdminAction audit;

    public AdminNoticeDetail edit(UUID adminId, UUID noticeId, NoticeEdit edit, String ip) {
        if (edit == null || edit.changesNothing()) {
            throw new NoticeEditIsEmptyException(noticeId);
        }
        AdminNoticeDetail updated =
                notices.update(noticeId, edit).orElseThrow(() -> new AdminNoticeNotFoundException(noticeId));
        audit.record(adminId, AdminAuditAction.EDIT_NOTICE, "notice", noticeId, ip);
        return updated;
    }
}
