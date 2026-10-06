package com.jaeychoi.omnime.domain.schedule.timepoll.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/** 시간 투표 만들기·답하기·정하기 입력이 규칙(설계 4절)에 맞지 않는다(400). 화면이 칸마다 다르게 알리도록 까닭을 가른다. */
public class InvalidTimePollException extends DomainException {

    private final Reason reason;

    public enum Reason {
        /** 성격이 일정·여정이 아니다(할 일·챌린지·기념일은 시간을 묻지 않는다). */
        CATEGORY,
        /** 후보 날짜가 28일을 넘는다. */
        RANGE_TOO_LONG,
        /** 후보 날짜가 없거나, 지난 날이 있거나, 기간의 끝이 시작보다 앞이다. */
        DATES_INVALID,
        /** 가능한 시간·소요 시간·소요 일수가 틀렸다(30분 경계, 소요 ≤ 가능한 시간, 이어진 날). */
        INVALID_WINDOW,
        /** 마감이 지금보다 앞이거나 첫 후보 시작보다 뒤다. */
        DEADLINE_INVALID,
        /** 만들 때 만든 사람의 답이 없다. */
        CREATOR_ANSWER_REQUIRED,
        /** 칸도 없고 "없어요"도 아니다 — 또는 둘 다다. */
        ANSWER_INVALID,
        /** 후보 밖의 칸이다. */
        CELL_OUTSIDE,
        /** 정하려는 시작이 후보 밖이거나 그 날 가능한 시간 안에 소요가 들어가지 않는다(시작 시각·첫날 중 맞는 하나가 아니다). */
        DECISION_OUTSIDE
    }

    public InvalidTimePollException(Reason reason) {
        super("invalid time poll: " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
