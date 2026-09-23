package com.jaeychoi.omnime.domain.admin.usage;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 가져오기가 어떻게 끝나는지. <b>출처가 둘이다</b> — {@code bySource}는 서버가 받은 해석 잡
 * ({@code interpretation_jobs}, 모든 빌드)이고 나머지는 앱 이벤트(계측된 빌드)다. 앱 버전 필터는 이벤트
 * 쪽에만 걸린다.
 *
 * <p>{@code submitFailureRate}는 제출 이벤트 중 실패 이벤트의 비율이다. 앱이 {@code import_submitted}를
 * 보내기 전에 남기므로 실패한 제출도 제출에 이미 들어 있다 — 분모에 실패를 다시 더하지 않는다.
 * 다시 보내기({@code source=retry})의 실패는 짝이 되는 제출 이벤트가 없어 이 비율에서 빼고
 * {@code retryFailed}에 따로 센다. {@code failed}는 다시 보내기까지 포함한 실패 이벤트 전체다.
 *
 * <p>{@code failureRateBySource}는 같은 비율을 입력 출처별로 나눈 것이다(다시 보내기 제외).
 */
public record ImportOutcomes(
        MetricWindow window,
        EventFilter filter,
        List<ImportSourceOutcome> bySource,
        FunnelStep submitted,
        FunnelStep failed,
        double submitFailureRate,
        List<SubmitFailure> failures,
        List<SourceFailureRate> failureRateBySource,
        FunnelValueCount retryFailed) {}
