package com.jaeychoi.omnime.domain.admin.inquiry;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 이미 답한 문의다. <b>덮어쓰기를 열지 않는다</b> — 답변은 사용자에게 이미 나간 글이라, 콘솔에서
 * 고치면 사용자가 받은 것과 기록에 남은 것이 갈린다. 덧붙일 말이 있으면 새 문의로 오는 것이 맞다.
 *
 * <p>요청이 잘못된 것이 아니라 지금 상태와 부딪힌 것이므로 400이 아니라 409로 나간다.
 */
public class InquiryAlreadyAnsweredException extends DomainException {

    public InquiryAlreadyAnsweredException(UUID inquiryId) {
        super("inquiry is already answered: " + inquiryId);
    }
}
