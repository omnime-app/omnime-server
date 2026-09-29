package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.List;
import java.util.UUID;

/**
 * 하위 작업을 건드리는 제안이 알아야 하는 것 — 담을 곳이 있는지, 지금 몇 줄인지, 몇 줄까지인지.
 *
 * <p><b>있는 일정에 관한 것은 일정 소유자 기준이다.</b> 함께 편집하는 사람이 불러도 하위 작업은 소유자의 일정에 붙고, 몇 줄까지는
 * 소유자의 요금제가 정한다(할 일인지는 대상 확인이 소유자의 종류로 본다). 부른 사람 기준인 것은 <b>새로 만들 일정</b>에 관한 두 가지뿐이다.
 *
 * <p>일정·카테고리·요금제를 이 모듈이 알면 안 되므로 포트로 둔다. {@code app:api}가 채운다.
 */
public interface ScheduleStepsLookup {

    /** 부른 사람에게 성격이 할 일(TODO)인 카테고리가 하나라도 있는가. 새 일정의 하위 작업이 보일 자리다. */
    boolean hasTodoCategory(UUID userId);

    /** 부른 사람이 새로 만드는 일정이 담을 수 있는 하위 작업 수. 요금제마다 다르다. */
    int maxStepsFor(UUID userId);

    /** 그 일정의 지금 하위 작업, 순서대로. 반복 일정이면 해낸 여부는 지금 회차의 것이다. */
    List<StepLine> stepsOf(UUID userId, UUID scheduleId);

    /** 그 일정이 담을 수 있는 하위 작업 수 — 소유자의 요금제다. */
    int maxStepsOn(UUID userId, UUID scheduleId);

    /** 하위 작업 제목의 글자 수. 요금제와 상관없다. */
    int maxTitleLength();
}
