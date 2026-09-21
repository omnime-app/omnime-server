package com.jaeychoi.omnime.domain.schedule.exception;

import java.util.List;

import com.jaeychoi.omnime.support.common.DomainException;

public class InvalidMilestoneDaysException extends DomainException {

    public InvalidMilestoneDaysException(List<Integer> days) {
        super("Milestone days must be 1..50000 and at most 20 of them: " + days);
    }
}
