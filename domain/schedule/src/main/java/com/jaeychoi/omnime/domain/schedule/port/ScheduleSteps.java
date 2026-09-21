package com.jaeychoi.omnime.domain.schedule.port;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStepProgress;

/** 일정에 달린 단계. 날짜가 없어 {@code schedules}가 아닌 자기 표에 산다({@link ScheduleStep}). */
public interface ScheduleSteps {

    List<ScheduleStep> of(UUID scheduleId);

    /**
     * 목록을 <b>통째로</b> 바꾼다. 순서 바꾸기·지우기·더하기가 한 번에 일어나는 화면이라, 낱개 연산으로
     * 나누면 중간 상태가 화면과 표 양쪽에 생긴다.
     */
    void replace(UUID scheduleId, List<ScheduleStep> steps);

    /**
     * 단계 하나의 체크를 바꾼다. <b>일정까지 함께 확인한다</b> — 단계 id만으로 고치면 남의 단계를
     * 번호만 알아내 건드릴 수 있다.
     *
     * @return 바꾼 행 수. 0이면 그 일정에 그런 단계가 없다
     */
    int setDone(UUID scheduleId, UUID stepId, Instant doneAt);

    /** 여러 일정의 진행률을 한 번에. 달력 한 화면이 서른 건이면 따로 묻는 요청이 서른 번 는다. */
    Map<UUID, ScheduleStepProgress> progressOf(Collection<UUID> scheduleIds);
}
