package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Instant;

/**
 * 한 일정의 켜진 링크들이 언제까지 켜져 있는지. 켜진 링크가 없는 일정에는 이것이 없다.
 *
 * @param until 켜진 링크 중 가장 늦게 끝나는 것의 끝. 끄기 전까지 켜 두는 링크가 하나라도 있으면 비어 있다
 */
public record LiveLinkSpan(Instant until) {

    /** 끄기 전까지 켜 두는 링크가 있다. */
    public boolean untilRevoked() {
        return until == null;
    }
}
