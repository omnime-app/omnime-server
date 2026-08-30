package com.jaeychoi.omnime.domain.interpretation.proposal;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 입력에서 일정이라 할 만한 것을 찾지 못한 경우다. 제목이나 시작 시각이 없으면 일정이 아니므로 제안으로
 * 남기지 않는다 — 없는 제목을 지어내거나 시작 시각을 현재로 채우면 사용자가 확인할 수 없는 사실을
 * 만들어내는 것이다.
 */
public class NoScheduleFoundException extends DomainException {

    public NoScheduleFoundException() {
        super("The input does not describe a schedule: a title and a startAt are required");
    }
}
