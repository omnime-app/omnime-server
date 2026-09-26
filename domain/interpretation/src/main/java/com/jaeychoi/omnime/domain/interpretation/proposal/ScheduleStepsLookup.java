package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.List;
import java.util.UUID;

/**
 * 하위 작업을 건드리는 제안이 알아야 하는 것 — 담을 곳이 있는지, 지금 몇 줄인지, 몇 줄까지인지.
 *
 * <p>일정·카테고리·요금제를 이 모듈이 알면 안 되므로 포트로 둔다. {@code app:api}가 채운다.
 */
public interface ScheduleStepsLookup {

    /** 성격이 할 일(TODO)인 카테고리가 하나라도 있는가. 없으면 하위 작업이 보일 자리가 없다. */
    boolean hasTaskCategory(UUID userId);

    /** 그 일정의 지금 하위 작업, 순서대로. */
    List<StepLine> stepsOf(UUID userId, UUID scheduleId);

    /** 한 일정이 담을 수 있는 하위 작업 수. 요금제마다 다르다. */
    int maxStepsFor(UUID userId);

    /** 하위 작업 제목의 글자 수. 요금제와 상관없다. */
    int maxTitleLength();
}
