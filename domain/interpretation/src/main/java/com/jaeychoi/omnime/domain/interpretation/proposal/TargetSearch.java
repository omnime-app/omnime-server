package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;

/**
 * 변경·취소·하위 작업 제안이 <b>어느 일정을 가리켰는지</b>의 사정. 생성에는 없다.
 *
 * <p>{@code reference}는 대상을 가리킨 조건이다. 에이전트·분석이 정해 둔 일정({@link ScheduleReference#scheduleId()})과 반복 일정의
 * 회차 범위를 담는다 — 반영할 때 어느 회차를 바꿀지를 여기서 읽는다.
 *
 * <p>{@code snapshots}는 정할 때 대상 각각의 시각이다. 수락할 때 그 사이 바뀌었는지 견주는 기준이다. 이 칸이 생기기 전의 제안과,
 * 검색·그날 일정에서 직접 고른 일정에는 없다.
 */
public record TargetSearch(
        ScheduleReference reference,
        Map<UUID, TargetSnapshot> snapshots,
        /**
         * 정해진 대상에서 변경이 왜 애매한지. {@link ProposalReviewReason#CHANGE_UNCLEAR}일 때만 있다 — 정한 대상의 모양에서 나온 판정이라
         * 정한 사정과 함께 둔다.
         */
        ChangeUnclearReason changeUnclearReason) {

    private static final TargetSearch NONE = new TargetSearch(null, Map.of(), null);

    public TargetSearch {
        snapshots = snapshots == null ? Map.of() : Map.copyOf(snapshots);
    }

    /** 변경의 애매함을 적기 전의 모양. */
    public TargetSearch(ScheduleReference reference, Map<UUID, TargetSnapshot> snapshots) {
        this(reference, snapshots, null);
    }

    /** 가리킨 적이 없다. 생성이거나, 이 칸이 생기기 전의 제안이다. */
    public static TargetSearch none() {
        return NONE;
    }

    /** 변경이 정해진 대상에서 애매한 까닭을 적은 사본. */
    public TargetSearch withChangeUnclear(ChangeUnclearReason reason) {
        return new TargetSearch(reference, snapshots, reason);
    }
}
