package com.jaeychoi.omnime.domain.admin.snapshot;

import java.time.Instant;

/**
 * 상태판의 DB 쪽 값을 읽는다. 상태별 개수는 <b>있는 부분 색인을 타는 조건만</b>, 가장 오래 기다린 것은 그 색인의 맨 앞 하나다. 색인이 없는 조건(보류된
 * 해석 잡, 재연결이 필요한 캘린더 등)은 표를 훑게 되므로 세지 않는다.
 */
public interface OpsQueueReadings {

    OpsSnapshot.DatabaseReadings read(Cutoffs cutoffs);

    /**
     * 셀 때의 기준 시각들. 기준 기간은 설정이 정하고 수집기가 시각으로 바꿔 넘긴다.
     *
     * @param interpretationStuckBefore 이보다 먼저 시작해 아직 RUNNING인 해석 잡은 멈춘 것
     * @param marketingClaimStaleBefore 이보다 먼저 가져가 아직 CLAIMED인 푸시 받는 사람은 오래 가져간 것
     */
    record Cutoffs(Instant now, Instant interpretationStuckBefore, Instant marketingClaimStaleBefore) {}
}
