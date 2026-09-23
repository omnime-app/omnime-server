package com.jaeychoi.omnime.domain.category;

import com.jaeychoi.omnime.support.common.DomainException;

/** 챌린지로 바꾸며 고른 반복이 챌린지가 쓰는 네 가지(매일·매주·매달·매년)가 아니다. */
public class InvalidChallengeRecurrenceException extends DomainException {

    public InvalidChallengeRecurrenceException(String recurrence) {
        super("Challenge recurrence must be DAILY, WEEKLY, MONTHLY or YEARLY: " + recurrence);
    }
}
