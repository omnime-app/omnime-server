package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.UUID;

/**
 * 변경·취소가 어느 일정을 가리키는지 물었을 때의 답. 셋 중 하나다.
 *
 * <p>셋으로 가르는 이유는 <b>사용자가 할 일이 다르기 때문이다.</b> 하나로 뭉치면 후보가 없는데도
 * "고르세요"라는 빈 목록을 띄우거나, 고를 수 있는데도 "다시 시도"만 주게 된다.
 *
 * <ul>
 *   <li>{@link #resolved} — 문턱을 넘은 후보가 하나. 그대로 반영한다.
 *   <li>{@link #ambiguous} — 문턱을 넘은 후보가 둘 이상. 사용자가 고른다.
 *   <li>{@link #notFound} — 문턱을 넘은 후보가 없다. 사용자가 힌트를 적어 다시 보낸다.
 * </ul>
 *
 * <p><b>문턱을 넘지 못한 후보는 없는 것으로 친다.</b> 점수가 낮은 것까지 목록에 올리면 "회의 변경"
 * 제안의 후보로 "치과 예약"이 뜬다. 문턱이 너무 높다면 후보를 억지로 보여줄 것이 아니라 실사용 점수
 * 분포를 보고 문턱을 낮추는 것이 맞다.
 */
public record ScheduleTargetResolution(UUID scheduleId, List<ScheduleTargetCandidate> candidates) {

    public ScheduleTargetResolution {
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
    }

    static ScheduleTargetResolution resolved(UUID scheduleId) {
        return new ScheduleTargetResolution(scheduleId, List.of());
    }

    static ScheduleTargetResolution ambiguous(List<ScheduleTargetCandidate> candidates) {
        return new ScheduleTargetResolution(null, candidates);
    }

    static ScheduleTargetResolution notFound() {
        return new ScheduleTargetResolution(null, List.of());
    }

    public boolean isResolved() {
        return scheduleId != null;
    }

    /** 고를 것이 있는지. 없으면 사용자가 할 수 있는 일은 다시 보내는 것뿐이다. */
    public boolean isAmbiguous() {
        return scheduleId == null && !candidates.isEmpty();
    }
}
