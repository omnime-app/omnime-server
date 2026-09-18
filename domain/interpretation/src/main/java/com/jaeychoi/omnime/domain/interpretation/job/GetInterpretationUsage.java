package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.QuotaPeriod;

import lombok.RequiredArgsConstructor;

/**
 * 사용량 한 벌. 숫자는 {@link InterpretationQuota}에서 받는다 — 콘솔이 따로 세면 앱의 "n / 30"과 상한
 * 판정이 보는 숫자와 어긋날 수 있다.
 */
@RequiredArgsConstructor
public class GetInterpretationUsage {

    private final InterpretationQuota quota;
    private final QuotaResetRepository resets;

    public InterpretationUsage of(UUID userId) {
        QuotaPeriod period = quota.periodOf(userId);
        // 이번 구간 안의 초기화라면 구간이 바로 그 시각에서 시작한다. 지난 구간의 초기화는 시작보다 앞선다.
        Instant lastResetAt =
                resets.latestResetAt(userId).filter(period.startsAt()::equals).orElse(null);
        return new InterpretationUsage(
                quota.used(userId), quota.limit(userId), period.startsAt(), period.resetsAt(), lastResetAt);
    }
}
