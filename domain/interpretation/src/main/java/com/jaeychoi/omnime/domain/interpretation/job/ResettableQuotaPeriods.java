package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.QuotaPeriod;
import com.jaeychoi.omnime.support.common.QuotaPeriods;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 초기화를 반영한 한도 구간. 원래 구간 안에서 초기화가 있었으면 <b>그 시각부터</b> 센다.
 *
 * <p><b>끝은 건드리지 않는다.</b> 초기화는 이번 구간의 셈을 비우는 것이지 구간을 옮기는 것이 아니다 —
 * 다음 달 1일에는 원래대로 새로 찬다.
 *
 * <p>지난 구간의 초기화는 무시한다. 시작을 원래 구간보다 앞으로 당기면 지난달 것까지 세게 된다.
 *
 * <p>세는 쪽(상한 판정, 앱의 "n / 30", 보관함 알림)이 모두 이 구간 하나를 보므로 초기화가 한 곳에만
 * 반영되는 일이 없다. 보관함 알림은 구간 시작이 발송 키라, 붙잡아 둔 요청이 있으면 초기화 뒤 한 번 더
 * 나간다 — 이제 보낼 수 있다는 것이 사실이므로 맞다.
 */
@RequiredArgsConstructor
public class ResettableQuotaPeriods implements QuotaPeriods {

    private final QuotaPeriods base;
    private final QuotaResetRepository resets;

    @Override
    public QuotaPeriod of(UUID userId) {
        QuotaPeriod period = base.of(userId);
        return resets.latestResetAt(userId)
                .filter(resetAt -> resetAt.isAfter(period.startsAt()) && resetAt.isBefore(period.resetsAt()))
                .map(resetAt -> new QuotaPeriod(resetAt, period.resetsAt()))
                .orElse(period);
    }
}
