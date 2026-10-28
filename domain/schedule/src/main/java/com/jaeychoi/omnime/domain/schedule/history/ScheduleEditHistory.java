package com.jaeychoi.omnime.domain.schedule.history;

import java.util.List;
import java.util.UUID;

/**
 * 일정의 수정 기록을 두는 곳. 기록은 일정을 지워도 남아(지움 표시) 되살리면 돌아오고, 탈퇴 정리로 일정과 함께 지워진다(저장소의
 * 외래 키가 한다).
 */
public interface ScheduleEditHistory {

    /** 기록을 남기지 않는 조립(시험, 기록을 모르는 자리). */
    ScheduleEditHistory NONE = new ScheduleEditHistory() {
        @Override
        public void append(ScheduleEditEntry entry) {}

        @Override
        public List<ScheduleEditEntry> newestFirst(UUID scheduleId, ScheduleEditCursor before, int limit) {
            return List.of();
        }

        @Override
        public void copy(UUID fromScheduleId, UUID toScheduleId) {}
    };

    void append(ScheduleEditEntry entry);

    /** 여러 줄을 한 번에(묶음 저장의 "만들었다"). 기본 구현은 한 줄씩 남긴다. */
    default void appendAll(List<ScheduleEditEntry> entries) {
        entries.forEach(this::append);
    }

    /**
     * 새것부터 {@code limit}줄. 차례는 시각 → id(같은 시각이면) 거꾸로다.
     *
     * @param before 이 줄보다 오래된 것만. 비어 있으면 처음부터
     */
    List<ScheduleEditEntry> newestFirst(UUID scheduleId, ScheduleEditCursor before, int limit);

    /** 계열을 나눴다 — 뒷부분도 앞의 기록을 이어 갖는다. 줄마다 새 id다. */
    void copy(UUID fromScheduleId, UUID toScheduleId);
}
