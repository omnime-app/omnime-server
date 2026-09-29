package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 같은 사람이 같은 일정을 이미 분석하고 있다(대기·실행 중). <b>한도를 깎지 않고</b> 아무것도 남기지 않는다 — 두 번 눌러
 * 두 번 쓰는 것을 막는 자리다. 판정은 한도를 세는 잠금 안에서 해서 동시에 온 둘 중 하나만 지나간다.
 */
public class AnalysisInProgressException extends DomainException {

    public AnalysisInProgressException(UUID scheduleId) {
        super("Schedule " + scheduleId + " is already being analyzed");
    }
}
