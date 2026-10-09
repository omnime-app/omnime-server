package com.jaeychoi.omnime.domain.schedule.sharing;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 함께하는 일정에서 자리가 허락하지 않는 일을 하려 했다(403). 남의 일정은 여기로 오지 않는다 — 존재를 감추려고 지금처럼
 * 404다. 함께하는 사람은 이미 그 일정을 아는 사람이라 이유를 준다.
 */
public class SchedulePermissionDeniedException extends DomainException {

    private final Reason reason;

    public enum Reason {
        /** 보기만 가능한 사람이 바꾸려 했다. */
        VIEW_ONLY,
        /** 체크만 가능한 사람이 내용(제목·시각·장소·메모·반복·하위 작업 목록)을 바꾸려 했다. */
        CHECK_ONLY,
        /** 소유자만 할 수 있는 일(사람·링크 관리)이다. */
        OWNER_ONLY,
        /** 소유자가 이 사람에게 가린 칸(하위 작업)을 건드리려 했다. */
        HIDDEN_FIELD,
        /**
         * 외부 캘린더에서 가져온 일정이라 아무도 고칠 수 없다(원본이 이긴다). 고치는 요청 자체는 409 {@code SCHEDULE_READ_ONLY}로
         * 거절하지만, 고치자는 제안을 만들 일(AI 분석)은 부르기 전에 여기서 막는다. 끝난 모임의 일정도 이 이유다 — 모두에게 보기만이다.
         */
        READ_ONLY,
        /**
         * 일정에 함께하는 사람(소유자·멤버, 모임 일정은 만든 사람·참여자)만 할 수 있는 일이다 — 모임 일정을 참여하지 않고 보는 자리(요청받음·신청함·
         * 보기만 하는 모임장)가 수정 기록을 열려 했다.
         */
        PARTICIPANT_ONLY
    }

    public SchedulePermissionDeniedException(UUID scheduleId, Reason reason) {
        super("schedule " + scheduleId + " does not allow this: " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
