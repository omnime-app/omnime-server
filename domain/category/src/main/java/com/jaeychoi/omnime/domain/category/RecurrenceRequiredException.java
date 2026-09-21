package com.jaeychoi.omnime.domain.category;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 챌린지로 바꾸려는데 반복을 받지 못했다.
 *
 * <p>챌린지는 반복이 필수다 — 하루짜리면 그것은 그냥 할 일이다. 기본값을 슬쩍 넣으면 안 된다:
 * 매일로 넣었는데 주 2회였던 사람은 매일 체크칸을 보게 된다.
 */
public class RecurrenceRequiredException extends DomainException {

    public RecurrenceRequiredException(CategoryType to) {
        super("Changing a category to " + to + " requires a recurrence");
    }
}
