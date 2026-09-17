package com.jaeychoi.omnime.domain.admin.metrics;

import java.util.List;

/**
 * "입력을 넣기까지 어디서 떨어지나"에 답하는 한 묶음.
 *
 * <p><b>{@code steps}의 배열 순서가 곧 화면 순서다.</b> 콘솔이 순서를 알고 있으면 단계를 하나 더할
 * 때마다 콘솔을 배포해야 한다. 순서를 정하는 곳이 서버 한 곳이라 그럴 일이 없다.
 *
 * <p>{@code mode}와 {@code filter}는 이 숫자가 어떤 기준으로 세어졌는지다. 화면이 요청한 값을 기억하는
 * 대신 응답에 적힌 것을 그린다.
 */
public record Funnel(
        MetricWindow window,
        FunnelMode mode,
        EventFilter filter,
        List<FunnelStep> steps,
        List<FunnelBreakdown> breakdowns) {}
