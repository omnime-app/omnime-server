package com.jaeychoi.omnime.domain.admin.inquiry;

import java.time.Clock;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 문의에 답한다. 콘솔이 문의를 <b>고칠 수 있는 유일한 경로</b>이고, 그래서 감사 로그를 남긴다 —
 * 이 글은 사용자에게 나가는 글이라 누가 썼는지가 남아야 한다.
 *
 * <p><b>한 번만 답한다.</b> 이미 답이 있으면 {@link InquiryAlreadyAnsweredException}이다. 조건은
 * 쓰기 자체에 붙어 있어서({@link AdminInquiryRepository#answerIfUnanswered}) 두 관리자가 같은 순간에
 * 답해도 나중 것이 먼저 것을 덮지 않는다. 미리 읽어 보는 것은 <b>구분을 위해서</b>다 — 없는 문의는
 * 404이고 이미 답한 문의는 409인데, 쓰기가 돌려주는 "아무 행도 바뀌지 않았다" 하나로는 그 둘이
 * 갈리지 않는다.
 *
 * <p><b>답이 적히면 문의한 사람에게 한 번 알린다</b>({@link InquiryAnswerNotices}) — 답 쓰기와 감사 로그가 한 트랜잭션이고 알림은 커밋
 * 뒤다. 거절한 답(이미 답함·없는 문의·경합에서 짐)은 알리지 않는다.
 *
 * <p>답을 적은 뒤 다시 읽어 돌려준다. 콘솔이 방금 쓴 값을 스스로 조립하지 않아야, 화면에 보이는
 * 것과 저장된 것이 갈리지 않는다.
 */
@RequiredArgsConstructor
public class AnswerInquiry {

    private final AdminInquiryRepository inquiries;
    private final RecordAdminAction audit;
    private final InquiryAnswerNotices notices;
    private final Clock clock;

    @Transactional
    public AdminInquiryDetail answer(UUID adminId, UUID inquiryId, String answer, String ip) {
        AdminInquiryDetail before =
                inquiries.findDetail(inquiryId).orElseThrow(() -> new AdminInquiryNotFoundException(inquiryId));
        if (before.answer() != null) {
            throw new InquiryAlreadyAnsweredException(inquiryId);
        }
        if (!inquiries.answerIfUnanswered(inquiryId, answer, adminId, clock.instant())) {
            // 읽고 쓰는 사이에 다른 관리자가 먼저 답했다. 결과는 같으므로 같은 예외로 답한다.
            throw new InquiryAlreadyAnsweredException(inquiryId);
        }
        audit.record(adminId, AdminAuditAction.ANSWER_INQUIRY, GetAdminInquiry.TARGET_TYPE, inquiryId, ip);
        AdminInquiryDetail after =
                inquiries.findDetail(inquiryId).orElseThrow(() -> new AdminInquiryNotFoundException(inquiryId));
        notices.answered(after.userId(), inquiryId, after.title());
        return after;
    }
}
