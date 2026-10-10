package com.jaeychoi.omnime.domain.user.withdrawal;

/**
 * 탈퇴할 때 남긴 사유. 사유는 하나를 고르고, 글은 {@link WithdrawalReason#OTHER}일 때만 받는다.
 *
 * <p><b>OTHER가 아니면 글을 버린다.</b> 앱이 사유를 바꾸면서 전에 적던 글을 함께 보내도 오류로 세우지 않는다 — 탈퇴를 막을 만한
 * 잘못이 아니고, 남기면 운영 콘솔에서 "쓰기 불편해요"에 엉뚱한 글이 붙는다.
 *
 * <p>글은 앞뒤 공백을 걷고 비었으면 없는 것으로 본다. 길이는 걷은 뒤에 센다. OTHER에 글이 없어도 된다.
 *
 * @param detail 사유가 OTHER이고 글을 적었을 때만 있다. 없으면 {@code null}
 */
public record WithdrawalFeedback(WithdrawalReason reason, String detail) {

    public static final int MAX_DETAIL_LENGTH = 200;

    public WithdrawalFeedback {
        if (reason == null) {
            throw new InvalidWithdrawalFeedbackException("reason is required");
        }
        if (reason != WithdrawalReason.OTHER && detail != null) {
            throw new IllegalArgumentException("detail is kept only for OTHER");
        }
    }

    /** 앱이 보낸 그대로를 받아 규칙에 맞게 다듬는다. */
    public static WithdrawalFeedback of(WithdrawalReason reason, String rawDetail) {
        if (reason == null) {
            throw new InvalidWithdrawalFeedbackException("reason is required");
        }
        if (reason != WithdrawalReason.OTHER) {
            return new WithdrawalFeedback(reason, null);
        }
        String detail = rawDetail == null ? "" : rawDetail.strip();
        if (detail.codePointCount(0, detail.length()) > MAX_DETAIL_LENGTH) {
            throw new InvalidWithdrawalFeedbackException("detail must not exceed " + MAX_DETAIL_LENGTH + " characters");
        }
        return new WithdrawalFeedback(reason, detail.isEmpty() ? null : detail);
    }
}
