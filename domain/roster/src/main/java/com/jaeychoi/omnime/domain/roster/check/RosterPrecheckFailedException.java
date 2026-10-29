package com.jaeychoi.omnime.domain.roster.check;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 사전 점검에서 모자람이 나와 다음 단계로 넘어갈 수 없다(409). 앱이 버튼을 꺼 두는 것을 믿지 않는다 — 서버가 같은 산수로 다시 막고, 앱이
 * 같은 숫자를 보여 주도록 점검 결과를 함께 든다.
 */
public class RosterPrecheckFailedException extends DomainException {

    private final transient RosterPrecheck precheck;

    public RosterPrecheckFailedException(UUID rosterId, RosterPrecheck precheck) {
        super("roster " + rosterId + " failed its precheck");
        this.precheck = precheck;
    }

    public RosterPrecheck precheck() {
        return precheck;
    }
}
