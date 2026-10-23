package com.jaeychoi.omnime.domain.schedule.usecase;

import java.util.List;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

/**
 * {@link CreateSchedules}의 쓰기 — 확인을 마친 새 일정들을 <b>한 트랜잭션</b>에 넣는다. 일정·알림과 수정 기록의 "만들었다"가 함께
 * 들어가거나 함께 빠진다. 일정만 있고 첫 기록이 없는 상태를 남기지 않는다.
 *
 * <p>확인과 따로 둔 것은 트랜잭션을 쓰기만큼만 열기 위해서다. 같은 클래스에서 부르면 트랜잭션이 걸리지 않는다(프록시를 거치지
 * 않는다).
 */
public class SaveNewSchedules {

    private final ScheduleRepository schedules;
    private final RecordScheduleEdit edits;

    public SaveNewSchedules(ScheduleRepository schedules, RecordScheduleEdit edits) {
        this.schedules = schedules;
        this.edits = edits;
    }

    /** 넣은 순서 그대로 돌려준다. */
    @Transactional
    public List<Schedule> save(List<Schedule> fresh) {
        List<Schedule> saved = schedules.insertAll(fresh);
        edits.createdAll(saved);
        return saved;
    }
}
