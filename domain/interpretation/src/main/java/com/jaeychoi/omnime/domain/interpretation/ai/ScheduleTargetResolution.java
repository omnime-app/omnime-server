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
 *   <li>{@link #resolved} — 대상이 정해졌다. 그대로 반영한다.
 *   <li>{@link #ambiguous} — 그럴듯한 것이 여럿인데 하나로 좁히지 못했다. 사용자가 고른다.
 *   <li>{@link #notFound} — 문턱을 넘은 후보가 없다. 사용자가 힌트를 적어 다시 보낸다.
 * </ul>
 *
 * <p><b>확정된 대상이 여럿일 수 있다.</b> "내일 일정 전부 하루 미뤄줘"는 한 마디로 여러 일정을
 * 가리키고, 그것은 애매한 것이 아니라 <b>정해진 것</b>이다. 애매함과 다건을 한 칸으로 뭉치면
 * "전부 옮겨"가 매번 사용자에게 되물어야 하는 제안이 된다.
 *
 * <p><b>문턱을 넘지 못한 후보는 없는 것으로 친다.</b> 점수가 낮은 것까지 목록에 올리면 "회의 변경"
 * 제안의 후보로 "치과 예약"이 뜬다. 문턱이 너무 높다면 후보를 억지로 보여줄 것이 아니라 실사용 점수
 * 분포를 보고 문턱을 낮추는 것이 맞다.
 */
public record ScheduleTargetResolution(
        List<UUID> scheduleIds, List<ScheduleTargetCandidate> candidates, boolean tooMany) {

    public ScheduleTargetResolution {
        scheduleIds = scheduleIds == null ? List.of() : List.copyOf(scheduleIds);
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
    }

    static ScheduleTargetResolution resolved(List<UUID> scheduleIds) {
        return new ScheduleTargetResolution(scheduleIds, List.of(), false);
    }

    /**
     * 상한만큼만 대상으로 삼았다. <b>생성과 같은 모양이다</b> — 한 입력에서 일정이 여섯 개 나와도
     * 다섯 개까지만 제안이 되고, 잘렸다는 사실을 함께 싣는다. 여기서도 다섯 건을 처리하고
     * 더 있었다고 말한다.
     */
    static ScheduleTargetResolution resolvedUpToLimit(List<UUID> scheduleIds) {
        return new ScheduleTargetResolution(scheduleIds, List.of(), true);
    }

    static ScheduleTargetResolution ambiguous(List<ScheduleTargetCandidate> candidates) {
        return new ScheduleTargetResolution(List.of(), candidates, false);
    }

    static ScheduleTargetResolution notFound() {
        return new ScheduleTargetResolution(List.of(), List.of(), false);
    }

    /**
     * "전부"라고 말했는데 한 번에 처리할 수 있는 수를 넘었다. <b>후보는 상한만큼 내밀되 더 있다는
     * 사실을 함께 싣는다.</b>
     *
     * <p>{@link #ambiguous}와 갈라 두는 이유는 화면이 할 말이 다르기 때문이다. 그쪽은 "어느 것인지
     * 골라 주세요"이지만 이쪽은 <b>"이만큼만 보여드려요"</b>가 함께 붙어야 한다 — 그 말이 없으면
     * 사용자는 다섯을 고르고 열두 건이 전부 처리된 줄 알고 떠난다.
     */
    static ScheduleTargetResolution tooManyTargets(List<ScheduleTargetCandidate> candidates) {
        return new ScheduleTargetResolution(List.of(), candidates, true);
    }

    public boolean isResolved() {
        return !scheduleIds.isEmpty();
    }

    /** 고를 것이 있는지. 없으면 사용자가 할 수 있는 일은 다시 보내는 것뿐이다. */
    public boolean isAmbiguous() {
        return scheduleIds.isEmpty() && !candidates.isEmpty();
    }

    /**
     * 상한에 걸려 잘렸는지. 화면이 "이만큼만 처리해요"를 덧붙일 근거다.
     *
     * <p>고를 후보를 잘랐을 때도, 처리할 대상을 잘랐을 때도 선다 — 사용자가 알아야 할 것은 같다:
     * <b>내민 것이 전부가 아니다.</b>
     */
    public boolean isTruncated() {
        return tooMany;
    }
}
