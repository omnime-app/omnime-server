package com.jaeychoi.omnime.domain.admin.withdrawal;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 운영 콘솔이 읽는 탈퇴 사유. 쓰는 쪽은 {@code domain:user}의 탈퇴다. */
public interface AdminWithdrawalFeedbackRepository {

    /** 기간 안({@code from} 포함, {@code to} 제외)에 탈퇴한 줄을 사유별로 센다. 한 줄도 없는 사유는 빠진다. */
    Map<String, Long> countByReason(MetricWindow window);

    /** 기간 안의 줄을 새것부터, {@code after}가 있으면 그 줄 다음부터 {@code limit}개. 글은 싣지 않는다. */
    List<WithdrawalFeedbackSummary> findPage(MetricWindow window, Optional<Position> after, int limit);

    /** 이 사람의 가장 최근 탈퇴 사유. 사유를 남기지 않았거나 익명화로 끊겼으면 비어 있다. 글은 싣지 않는다. */
    Optional<WithdrawalFeedbackSummary> findLatestOf(UUID userId);

    /** 한 줄의 상세. 글이 실린다. */
    Optional<AdminWithdrawalFeedback> findById(UUID id);

    /** 넘기기의 기준 — 마지막으로 받은 줄의 탈퇴 시각과 id. */
    record Position(Instant withdrawnAt, UUID id) {}
}
