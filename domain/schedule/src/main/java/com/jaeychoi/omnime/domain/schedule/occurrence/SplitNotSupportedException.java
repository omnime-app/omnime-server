package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * "이 일정부터 앞으로 전부"를 허용하지 않는 계열이다 — 챌린지와 기념일. 챌린지를 쪼개면 연속 기록과 성적이 새 계열에서
 * 처음부터 세어지고, 처음 해를 적은 기념일은 새 계열이 지난 해의 회차를 다시 만든다(2026-09-25 결정 Q-B).
 */
public class SplitNotSupportedException extends DomainException {

    public SplitNotSupportedException(UUID scheduleId) {
        super("Schedule " + scheduleId + " cannot be split into this-and-following");
    }
}
