package com.jaeychoi.omnime.domain.schedule.sharing;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 고치려던 사이 다른 사람이 먼저 바꿨다(409). 앱이 자기가 본 버전을 실어 보냈을 때만 난다 — 버전을 보내지 않는 옛 앱은 지금처럼
 * 나중 저장이 이긴다.
 *
 * @see ScheduleMembers#versionOf
 */
public class ScheduleChangedException extends DomainException {

    private final transient LastEdit lastEdit;
    private final String lastEditorName;

    public ScheduleChangedException(UUID scheduleId, LastEdit lastEdit, String lastEditorName) {
        super("schedule " + scheduleId + " changed after it was read");
        this.lastEdit = lastEdit;
        this.lastEditorName = lastEditorName;
    }

    /** 먼저 바꾼 사람의 닉네임. 모르거나 익명화된 사람이면 비어 있다. */
    public String lastEditorName() {
        return lastEditorName;
    }

    /** 먼저 바꾼 사람. 함께 보는 값이 아닌 것(소유자의 카테고리)만 바뀌었으면 비어 있을 수 있다. */
    public LastEdit lastEdit() {
        return lastEdit;
    }
}
