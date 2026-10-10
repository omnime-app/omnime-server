package com.jaeychoi.omnime.domain.admin.withdrawal;

import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 탈퇴 사유 한 줄의 상세. <b>여는 순간을 감사 로그에 남긴다</b> — "기타"의 글은 사용자가 직접 적은 글이다. 목록이 글을 싣지 않는 것과
 * 이 기록은 한 쌍이다(문의 상세와 같다).
 *
 * <p><b>찾은 뒤에 남긴다.</b> 먼저 남기면 없는 id를 훑는 것만으로 기록이 쌓인다.
 */
@RequiredArgsConstructor
public class GetWithdrawalFeedback {

    static final String TARGET_TYPE = "withdrawal_feedback";

    private final AdminWithdrawalFeedbackRepository feedbacks;
    private final RecordAdminAction audit;

    public AdminWithdrawalFeedback byId(UUID adminId, UUID id, String ip) {
        AdminWithdrawalFeedback found =
                feedbacks.findById(id).orElseThrow(() -> new WithdrawalFeedbackNotFoundException(id));
        audit.record(adminId, AdminAuditAction.VIEW_WITHDRAWAL_FEEDBACK, TARGET_TYPE, id, ip);
        return found;
    }
}
