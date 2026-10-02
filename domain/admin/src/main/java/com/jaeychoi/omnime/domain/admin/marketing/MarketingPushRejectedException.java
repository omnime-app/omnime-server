package com.jaeychoi.omnime.domain.admin.marketing;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 요청은 맞지만 <b>지금 상태와 부딪혀</b> 보낼 수 없다. 그래서 409다 — 야간이 끝나거나, 바뀐 받는 사람 수를 다시
 * 확인하면 같은 요청이 통과한다.
 *
 * <p>{@link #currentRecipients()}는 지금 센 받는 사람 수다. 화면은 이 값으로 확인 창을 다시 띄운다.
 */
public class MarketingPushRejectedException extends DomainException {

    public enum Reason {
        /** 오후 9시~오전 8시(Asia/Seoul). 야간 수신 동의를 받지 않으므로 그 시간에는 보내지 않는다. */
        QUIET_HOURS,
        /** 운영자가 확인한 받는 사람 수가 지금 센 값과 다르다. 그 사이 동의를 끄거나 켠 사람이 있다. */
        AUDIENCE_CHANGED,
        /** 받을 사람이 없다. */
        NO_RECIPIENTS
    }

    private final Reason reason;
    private final long currentRecipients;

    public MarketingPushRejectedException(Reason reason, long currentRecipients, String message) {
        super(message);
        this.reason = reason;
        this.currentRecipients = currentRecipients;
    }

    public Reason reason() {
        return reason;
    }

    public long currentRecipients() {
        return currentRecipients;
    }
}
