package com.jaeychoi.omnime.domain.schedule.sharing.link;

import com.jaeychoi.omnime.support.common.DomainException;

/** 링크를 만들거나 고치는 값이 틀렸다(400). 요금제가 허락하지 않는 옵션은 여기가 아니라 402다. */
public class InvalidShareLinkException extends DomainException {

    private final Reason reason;

    public enum Reason {
        /** 이 링크의 인원이 1명(고칠 때는 이 링크로 들어와 함께하는 사람)보다 적거나 일정에 남은 자리보다 많다. */
        SEATS_OUT_OF_RANGE,
        /** 보낸 곳의 이름이 너무 길다. */
        LABEL_TOO_LONG,
        /** 끄기 전까지 켜 두는 링크에 기간을 함께 보냈다. */
        DURATION_WITH_UNTIL_REVOKED
    }

    public InvalidShareLinkException(Reason reason) {
        super("share link option is invalid: " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
