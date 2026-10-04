package com.jaeychoi.omnime.domain.schedule.team.reconfirm;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * 모임 일정이 바뀌었다는 소식을 받는 곳 — 시간·장소 변경 알림을 보내는 쪽이 구현한다. 다시 묻기를 적은 뒤, 알릴 것이 있을 때만 부른다
 * ({@link TeamChangeEffect#RECONFIRM}·{@link TeamChangeEffect#NOTIFY_ONLY}).
 */
@FunctionalInterface
public interface TeamScheduleChangeNotices {

    /** 아무에게도 알리지 않는다. 알림을 아직 잇지 않은 조립과 시험에 쓴다. */
    TeamScheduleChangeNotices NONE = notice -> {};

    void changed(Notice notice);

    /**
     * @param occurrenceDate 회차 하나를 고쳤으면 그 원래 날짜. 계열을 고쳤으면 비어 있다
     * @param reconfirmed 다시 묻기를 받은 사람들. 알리기만이면 비어 있다
     */
    record Notice(
            UUID scheduleId,
            UUID teamId,
            UUID editorId,
            LocalDate occurrenceDate,
            TeamChangeEffect effect,
            TeamScheduleChange change,
            List<UUID> reconfirmed) {

        public Notice {
            reconfirmed = List.copyOf(reconfirmed);
        }
    }
}
