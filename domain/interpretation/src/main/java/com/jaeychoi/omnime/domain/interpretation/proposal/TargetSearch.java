package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationOrigin;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;

/**
 * 변경·취소·하위 작업 제안이 <b>대상을 어떻게 찾았는지</b>. 생성에는 없다.
 *
 * <p>{@code reference}와 {@code origin}은 <b>다시 찾기의 재료</b>다. 찾다가 고장 난 제안을 AI를 다시
 * 부르지 않고 같은 조건으로 한 번 더 찾으려면, 모델이 뽑아 준 조건과 요청이 어디서 왔는지가 제안에 남아
 * 있어야 한다. 이 칸이 생기기 전에 쌓인 제안에는 없다.
 *
 * <p>{@code notFoundReason}과 {@code weakCandidateIds}는 못 찾았을 때만 찬다. 앞은 왜 못 찾았는지이고,
 * 뒤는 문턱에는 못 미쳤지만 가장 가까웠던 일정들이다 — {@code targetCandidateIds}와 섞지 않는 이유는
 * 그쪽이 "이 중 하나"라고 서버가 말할 수 있는 것이고 이쪽은 "이 중에 있나요"라고 물을 수밖에 없는 것이기
 * 때문이다. 순서는 점수가 높은 것부터다.
 *
 * <p>{@code searchWidened}는 비슷한 일정을 말한 기간 밖(앞뒤로 넓힌 기간)에서 찾았다는 표시다.
 * {@code blockedMatch}는 못 찾았을 때 검색어가 가리킨 바꿀 수 없는 일정(공휴일·가져온 일정)이다.
 *
 * <p>{@code snapshots}는 찾을 때 대상·후보·비슷한 일정 각각의 시각이다. 사용자가 고른 뒤에도 남긴다 — 수락할 때 그
 * 사이 바뀌었는지 견주는 기준이다. 이 칸이 생기기 전의 제안과, 검색·그날 일정에서 직접 고른 일정에는 없다.
 *
 * <p>{@code remainingCount}는 "전부" 취소가 상한(5)에서 잘려 남겨 둔 수다. 0이면 잘리지 않았다. 이어서 불러오기의
 * 근거다.
 *
 * <p>{@code pickedBy}는 "그거·방금 만든 일정"으로 가리킨 요청에서 서버가 무엇을 보고 대상을 골랐는지다(3-6). 그 밖에는 없다.
 */
public record TargetSearch(
        ScheduleReference reference,
        InterpretationOrigin origin,
        TargetNotFoundReason notFoundReason,
        List<UUID> weakCandidateIds,
        boolean searchWidened,
        BlockedMatch blockedMatch,
        Map<UUID, TargetSnapshot> snapshots,
        int remainingCount,
        TargetPickedBy pickedBy,
        /**
         * 정해진 대상에서 변경이 왜 애매한지. {@link ProposalReviewReason#CHANGE_UNCLEAR}일 때만 있다 — 찾은 대상의 모양에서 나온 판정이라
         * 찾은 사정과 함께 둔다. 다시 찾으면 비워진다(다시 찾은 대상은 어차피 반영하지 않고 묻는다).
         */
        ChangeUnclearReason changeUnclearReason) {

    private static final TargetSearch NONE =
            new TargetSearch(null, null, null, List.of(), false, null, Map.of(), 0, null, null);

    public TargetSearch {
        origin = origin == null ? InterpretationOrigin.direct() : origin;
        weakCandidateIds = weakCandidateIds == null ? List.of() : List.copyOf(weakCandidateIds);
        snapshots = snapshots == null ? Map.of() : Map.copyOf(snapshots);
        remainingCount = Math.max(0, remainingCount);
    }

    /** 변경의 애매함을 적기 전의 모양. */
    public TargetSearch(
            ScheduleReference reference,
            InterpretationOrigin origin,
            TargetNotFoundReason notFoundReason,
            List<UUID> weakCandidateIds,
            boolean searchWidened,
            BlockedMatch blockedMatch,
            Map<UUID, TargetSnapshot> snapshots,
            int remainingCount,
            TargetPickedBy pickedBy) {
        this(
                reference,
                origin,
                notFoundReason,
                weakCandidateIds,
                searchWidened,
                blockedMatch,
                snapshots,
                remainingCount,
                pickedBy,
                null);
    }

    /** 최근 일정으로 고르기가 생기기 전의 모양. */
    public TargetSearch(
            ScheduleReference reference,
            InterpretationOrigin origin,
            TargetNotFoundReason notFoundReason,
            List<UUID> weakCandidateIds,
            boolean searchWidened,
            BlockedMatch blockedMatch,
            Map<UUID, TargetSnapshot> snapshots,
            int remainingCount) {
        this(
                reference,
                origin,
                notFoundReason,
                weakCandidateIds,
                searchWidened,
                blockedMatch,
                snapshots,
                remainingCount,
                null);
    }

    /** 이어서 불러오기가 생기기 전의 모양. */
    public TargetSearch(
            ScheduleReference reference,
            InterpretationOrigin origin,
            TargetNotFoundReason notFoundReason,
            List<UUID> weakCandidateIds,
            boolean searchWidened,
            BlockedMatch blockedMatch,
            Map<UUID, TargetSnapshot> snapshots) {
        this(reference, origin, notFoundReason, weakCandidateIds, searchWidened, blockedMatch, snapshots, 0);
    }

    /** 찾을 때 시각을 남기기 전의 모양. */
    public TargetSearch(
            ScheduleReference reference,
            InterpretationOrigin origin,
            TargetNotFoundReason notFoundReason,
            List<UUID> weakCandidateIds,
            boolean searchWidened,
            BlockedMatch blockedMatch) {
        this(reference, origin, notFoundReason, weakCandidateIds, searchWidened, blockedMatch, Map.of(), 0);
    }

    /** 넓혀 찾기가 생기기 전의 모양. */
    public TargetSearch(
            ScheduleReference reference,
            InterpretationOrigin origin,
            TargetNotFoundReason notFoundReason,
            List<UUID> weakCandidateIds) {
        this(reference, origin, notFoundReason, weakCandidateIds, false, null);
    }

    /** 바꿀 수 없는 일정 알림이 생기기 전의 모양. */
    public TargetSearch(
            ScheduleReference reference,
            InterpretationOrigin origin,
            TargetNotFoundReason notFoundReason,
            List<UUID> weakCandidateIds,
            boolean searchWidened) {
        this(reference, origin, notFoundReason, weakCandidateIds, searchWidened, null);
    }

    /** 찾은 적이 없다. 생성이거나, 이 칸이 생기기 전의 제안이다. */
    public static TargetSearch none() {
        return NONE;
    }

    /** 다시 찾을 조건이 남아 있는지. */
    public boolean canSearchAgain() {
        return reference != null;
    }

    /** 사용자가 대상을 고른 뒤. 비슷한 일정은 뜻을 잃지만 어떻게 찾았는지는 기록으로 남긴다. */
    TargetSearch withoutWeakCandidates() {
        return new TargetSearch(
                reference,
                origin,
                notFoundReason,
                List.of(),
                searchWidened,
                blockedMatch,
                snapshots,
                remainingCount,
                pickedBy,
                changeUnclearReason);
    }

    /** 변경이 정해진 대상에서 애매한 까닭을 적은 사본. */
    public TargetSearch withChangeUnclear(ChangeUnclearReason reason) {
        return new TargetSearch(
                reference,
                origin,
                notFoundReason,
                weakCandidateIds,
                searchWidened,
                blockedMatch,
                snapshots,
                remainingCount,
                pickedBy,
                reason);
    }
}
