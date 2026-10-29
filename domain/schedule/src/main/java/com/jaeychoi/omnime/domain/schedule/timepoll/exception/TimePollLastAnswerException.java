package com.jaeychoi.omnime.domain.schedule.timepoll.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 이 답이 마지막 답이라 보내면 조율이 마감된다 — 마지막 답을 받지 않는 답하기({@code AnswerTimePoll#answerUnlessLast})가 아무것도 쓰지
 * 않고 던진다. Omni가 바로 보내는 답이 이 길이다: 마감과 "모두 답했어요" 알림은 되돌릴 수 없어 사람이 카드에서 보내게 한다.
 */
public class TimePollLastAnswerException extends DomainException {

    public TimePollLastAnswerException(UUID pollId) {
        super("time poll " + pollId + " would close with this answer");
    }
}
