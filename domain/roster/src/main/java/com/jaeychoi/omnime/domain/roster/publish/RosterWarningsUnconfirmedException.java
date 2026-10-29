package com.jaeychoi.omnime.domain.roster.publish;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 게시 확인 창이 보여 준 "규칙을 어긴 칸이 N개"가 지금 다듬기와 다르다(409). 앱이 묻는 것을 믿지 않는다 — 허용되지 않은 경고가 있으면
 * 확인한 수를 함께 보내야 하고, 그사이 다듬기가 바뀌었으면 지금 수를 돌려준다.
 */
public class RosterWarningsUnconfirmedException extends DomainException {

    private final int openWarnings;

    public RosterWarningsUnconfirmedException(UUID rosterId, int openWarnings) {
        super("roster " + rosterId + " has " + openWarnings + " unconfirmed open warnings");
        this.openWarnings = openWarnings;
    }

    public int openWarnings() {
        return openWarnings;
    }
}
