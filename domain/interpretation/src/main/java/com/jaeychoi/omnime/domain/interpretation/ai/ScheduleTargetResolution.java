package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.BlockedMatch;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetNotFoundReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetPickedBy;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSearch;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;

/**
 * 변경·취소가 어느 일정을 가리키는지 물었을 때의 답. 셋 중 하나다.
 *
 * <p>셋으로 가르는 이유는 <b>사용자가 할 일이 다르기 때문이다.</b> 하나로 뭉치면 후보가 없는데도
 * "고르세요"라는 빈 목록을 띄우거나, 고를 수 있는데도 "다시 시도"만 주게 된다.
 *
 * <ul>
 *   <li>{@link #resolved} — 대상이 정해졌다. 그대로 반영한다.
 *   <li>{@link #ambiguous} — 그럴듯한 것이 여럿인데 하나로 좁히지 못했다. 사용자가 고른다.
 *   <li>{@link #notFound} — 문턱을 넘은 후보가 없다. 왜 없는지({@code notFoundReason})에 따라 사용자가
 *       새로 만들거나, 비슷한 일정 중에 고르거나, 다시 찾는다.
 * </ul>
 *
 * <p><b>확정된 대상이 여럿일 수 있다.</b> "내일 일정 전부 하루 미뤄줘"는 한 마디로 여러 일정을
 * 가리키고, 그것은 애매한 것이 아니라 <b>정해진 것</b>이다. 애매함과 다건을 한 칸으로 뭉치면
 * "전부 옮겨"가 매번 사용자에게 되물어야 하는 제안이 된다.
 *
 * <p><b>문턱을 넘지 못한 후보는 고를 후보가 아니다.</b> 점수가 낮은 것까지 {@code candidates}에 올리면 "회의
 * 변경" 제안의 후보로 "치과 예약"이 뜬다. 그래도 가장 가까웠던 몇 건은 {@code weakCandidates}로 따로
 * 싣는다 — "이 중 하나"가 아니라 "이 중에 있나요"로 묻는 자리라, 빈손으로 끝나는 것보다 낫다.
 *
 * <p>{@code recurring}은 확정된 대상 중 <b>반복 계열이 있는지</b>다. 계열을 바꾸면 모든 회차가 함께 바뀌므로
 * 그런 제안은 자동으로 반영하지 않는다.
 *
 * <p>{@code searchWidened}는 비슷한 일정을 <b>말한 기간 밖에서</b> 찾았다는 뜻이다. 말한 기간에는 아무것도 없어
 * 앞뒤로 넓혀 봤고, 그래서 대상으로 정하지 않았다 — 앱은 "가까운 날에 비슷한 일정이 있어요"라고 말한다.
 *
 * <p>{@code blockedMatch}는 못 찾았을 때 검색어가 가리킨 <b>바꿀 수 없는 일정</b>(공휴일·가져온 일정)이다.
 *
 * <p>{@code snapshots}는 대상·후보·비슷한 일정 각각의 <b>찾을 때 시각</b>이다. 수락할 때 그 사이 바뀌었는지 본다.
 *
 * <p>{@code remainingCount}는 "전부" 취소가 상한에서 잘렸을 때 <b>남겨 둔 수</b>다. 조회 상한 안에서 센 것이라 그보다
 * 많을 수 있다 — 이어서 불러오면 다시 센다.
 *
 * <p>{@code pickedBy}는 이름·날짜 없이 "그거·방금 만든 일정"으로 가리킨 요청에서 <b>무엇을 보고 골랐는지</b>다(3-6).
 * 그렇게 고른 대상은 언제나 확인을 받는다.
 */
public record ScheduleTargetResolution(
        List<UUID> scheduleIds,
        List<ScheduleTargetCandidate> candidates,
        boolean tooMany,
        TargetNotFoundReason notFoundReason,
        List<ScheduleTargetCandidate> weakCandidates,
        boolean recurring,
        boolean searchWidened,
        BlockedMatch blockedMatch,
        Map<UUID, TargetSnapshot> snapshots,
        int remainingCount,
        TargetPickedBy pickedBy) {

    public ScheduleTargetResolution {
        scheduleIds = scheduleIds == null ? List.of() : List.copyOf(scheduleIds);
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
        weakCandidates = weakCandidates == null ? List.of() : List.copyOf(weakCandidates);
        snapshots = snapshots == null ? Map.of() : Map.copyOf(snapshots);
    }

    static ScheduleTargetResolution resolved(List<ScheduleTargetCandidate> targets) {
        return new ScheduleTargetResolution(
                idsOf(targets),
                List.of(),
                false,
                null,
                List.of(),
                anyRecurring(targets),
                false,
                null,
                snapshotsOf(targets),
                0,
                null);
    }

    /**
     * 상한만큼만 대상으로 삼았다. <b>생성과 같은 모양이다</b> — 한 입력에서 일정이 여섯 개 나와도
     * 다섯 개까지만 제안이 되고, 잘렸다는 사실을 함께 싣는다. 여기서도 다섯 건을 처리하고
     * 더 있었다고 말한다.
     */
    static ScheduleTargetResolution resolvedUpToLimit(List<ScheduleTargetCandidate> targets, int remaining) {
        return new ScheduleTargetResolution(
                idsOf(targets),
                List.of(),
                true,
                null,
                List.of(),
                anyRecurring(targets),
                false,
                null,
                snapshotsOf(targets),
                remaining,
                null);
    }

    static ScheduleTargetResolution ambiguous(List<ScheduleTargetCandidate> candidates) {
        return new ScheduleTargetResolution(
                List.of(), candidates, false, null, List.of(), false, false, null, snapshotsOf(candidates), 0, null);
    }

    /**
     * 찾지 못했다. <b>까닭이 없는 경우가 하나 있다</b> — 조건이 아무것도 가리키지 못해 찾아보지도 않았을
     * 때다. 그때는 "없어요"라고 단정할 근거도, 다시 찾을 근거도 없다.
     */
    public static ScheduleTargetResolution notFound() {
        return notFound(null, List.of());
    }

    static ScheduleTargetResolution notFound(TargetNotFoundReason reason, List<ScheduleTargetCandidate> weak) {
        return new ScheduleTargetResolution(
                List.of(), List.of(), false, reason, weak, false, false, null, snapshotsOf(weak), 0, null);
    }

    /**
     * 말한 기간 밖에서만 비슷한 일정을 찾았다. 까닭은 {@code NO_CLOSE_MATCH}이고 — 사용자가 할 일은 "이 중에
     * 있나요"로 같다 — 넓혀 찾았다는 사실을 따로 싣는다. 문턱을 넘었더라도 대상으로 정하지 않는다.
     */
    static ScheduleTargetResolution foundNearby(List<ScheduleTargetCandidate> weak) {
        return new ScheduleTargetResolution(
                List.of(),
                List.of(),
                false,
                TargetNotFoundReason.NO_CLOSE_MATCH,
                weak,
                false,
                true,
                null,
                snapshotsOf(weak),
                0,
                null);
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
        return new ScheduleTargetResolution(
                List.of(), candidates, true, null, List.of(), false, false, null, snapshotsOf(candidates), 0, null);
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

    /**
     * 대상을 정하지 못했을 때 사용자에게 묻는 이유. 정했으면 비어 있다 — 그때 묻는지는 자동화 설정이 정한다.
     *
     * <p>해석 직후와 다시 찾기가 같은 판정을 써야 해서 여기 둔다. 한쪽만 고치면 같은 결과가 경로에 따라
     * 다른 카드로 그려진다.
     */
    public ProposalReviewReason unresolvedReason() {
        if (isResolved()) {
            return null;
        }
        if (tooMany) {
            return ProposalReviewReason.TARGET_TOO_MANY;
        }
        return isAmbiguous() ? ProposalReviewReason.TARGET_AMBIGUOUS : ProposalReviewReason.TARGET_NOT_FOUND;
    }

    /**
     * 이 결과를 제안에 남길 모양. 해석 직후와 다시 찾기가 같은 것을 남겨야 해서 한 곳에서 만든다 — 한쪽만 칸을
     * 더하면 같은 결과가 경로에 따라 다른 카드로 그려진다.
     */
    public TargetSearch searchOf(ScheduleReference reference, InterpretationOrigin origin) {
        return new TargetSearch(
                reference,
                origin,
                notFoundReason,
                weakCandidateIds(),
                searchWidened,
                blockedMatch,
                snapshots,
                remainingCount,
                pickedBy);
    }

    /** 검색어가 가리킨 바꿀 수 없는 일정을 붙인 사본. 못 찾았을 때만 쓴다. */
    ScheduleTargetResolution withBlockedMatch(BlockedMatch match) {
        return new ScheduleTargetResolution(
                scheduleIds,
                candidates,
                tooMany,
                notFoundReason,
                weakCandidates,
                recurring,
                searchWidened,
                match,
                snapshots,
                remainingCount,
                pickedBy);
    }

    /**
     * 최근 기록에서 고른 대상. <b>정했더라도 확인을 받는다</b> — 사용자는 이름을 대지 않았고, 서버가 짚은 것이 맞는지는
     * 사용자만 안다. 하위 작업 제안이면 대상으로 정하지 않고 고를 후보 하나로 내민다: 고른 일정이 할 일 종류인지를
     * 수락하는 자리가 본다.
     */
    static ScheduleTargetResolution pickedRecently(
            ScheduleTargetCandidate picked, TargetPickedBy by, boolean asCandidate) {
        List<ScheduleTargetCandidate> one = List.of(picked);
        return new ScheduleTargetResolution(
                asCandidate ? List.of() : idsOf(one),
                asCandidate ? one : List.of(),
                false,
                null,
                List.of(),
                !asCandidate && picked.recurring(),
                false,
                null,
                snapshotsOf(one),
                0,
                by);
    }

    public List<UUID> candidateIds() {
        return idsOf(candidates);
    }

    public List<UUID> weakCandidateIds() {
        return idsOf(weakCandidates);
    }

    private static List<UUID> idsOf(List<ScheduleTargetCandidate> targets) {
        return targets.stream().map(ScheduleTargetCandidate::scheduleId).toList();
    }

    private static Map<UUID, TargetSnapshot> snapshotsOf(List<ScheduleTargetCandidate> found) {
        Map<UUID, TargetSnapshot> taken = new java.util.LinkedHashMap<>();
        found.forEach(candidate -> taken.putIfAbsent(candidate.scheduleId(), candidate.snapshot()));
        return taken;
    }

    private static boolean anyRecurring(List<ScheduleTargetCandidate> targets) {
        return targets.stream().anyMatch(ScheduleTargetCandidate::recurring);
    }
}
