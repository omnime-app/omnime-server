package com.jaeychoi.omnime.domain.admin.notice;

import java.util.List;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;
import com.jaeychoi.omnime.domain.admin.notice.image.AttachNoticeImages;

import lombok.RequiredArgsConstructor;

/**
 * 공지를 고친다. <b>고친 것도 남긴다</b> — 사용자가 이미 읽은 글이 바뀔 수 있고, 그때 무엇이 언제
 * 바뀌었는지는 쓴 기록만으로는 답할 수 없다.
 *
 * <p>본문을 고칠 때만 사진 묶음을 다시 맞춘다. 제목이나 고정만 바꾸는 수정은 사진을 건드리지 않는다.
 */
@RequiredArgsConstructor
public class EditNotice {

    private final AdminNoticeRepository notices;
    private final RecordAdminAction audit;
    private final AttachNoticeImages images;

    @Transactional
    public AdminNoticeDetail edit(UUID adminId, UUID noticeId, NoticeEdit edit, String ip) {
        if (edit == null || edit.changesNothing()) {
            throw new NoticeEditIsEmptyException(noticeId);
        }
        List<UUID> imageIds = edit.content() == null ? null : images.verify(edit.content(), noticeId);
        AdminNoticeDetail updated =
                notices.update(noticeId, edit).orElseThrow(() -> new AdminNoticeNotFoundException(noticeId));
        if (imageIds != null) {
            images.attach(noticeId, imageIds);
        }
        audit.record(adminId, AdminAuditAction.EDIT_NOTICE, "notice", noticeId, ip);
        return updated;
    }
}
