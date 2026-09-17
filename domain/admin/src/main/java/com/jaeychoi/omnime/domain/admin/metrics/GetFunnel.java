package com.jaeychoi.omnime.domain.admin.metrics;

import java.util.List;

import lombok.RequiredArgsConstructor;

/**
 * 입력이 일정이 되기까지 어디서 떨어지는지.
 *
 * <p><b>단계와 순서를 서버가 든다.</b> 콘솔이 이 목록을 알고 있으면 단계를 하나 더할 때마다 콘솔을
 * 배포해야 한다. 이름은 앱이 보내는 그대로이고, 사람이 읽는 말로 옮기는 일만 콘솔이 한다.
 */
@RequiredArgsConstructor
public class GetFunnel {

    /** 여러 이벤트로 이루어진 단계의 이름. 앱이 보내는 이벤트 이름이 아니라 서버가 붙인 이름이다. */
    public static final String INPUT_COMPLETED = "input_completed";

    /**
     * <b>좁아지는 길만 단계로 둔다.</b> 앞 단계를 지난 사람의 일부가 다음 단계에 오는 관계라야 두
     * 숫자의 차이가 이탈이 된다.
     *
     * <p>그래서 {@code add_action_dismissed}(고르지 않고 닫음)와 {@code proposal_rejected}(제안 거절)는
     * 여기 없다. 둘은 어떤 단계의 <b>형제</b>이지 다음 단계가 아니라, 나란히 그리면 70과 30이 위아래로
     * 놓여 마치 30이 70에서 더 좁아진 것처럼 읽힌다.
     *
     * <p><b>"입력 완료"는 가져오기 제출 또는 직접 만들기다.</b> 추가 버튼에서 "직접 입력"을 고른 사람은
     * {@code import_submitted}를 보내지 않고 {@code manual_event_created}로 끝난다. 제출만 세면 그 사람들이
     * 전부 이탈로 보인다. 두 이벤트 각각의 숫자는 {@link FunnelStep#parts()}에 남는다.
     */
    private static final List<FunnelStepDefinition> STEPS = List.of(
            FunnelStepDefinition.single("add_button_expanded"),
            FunnelStepDefinition.single("add_action_selected"),
            new FunnelStepDefinition(INPUT_COMPLETED, List.of("import_submitted", "manual_event_created")),
            FunnelStepDefinition.single("proposal_accepted"));

    /**
     * 쪼개 볼 축. <b>"몇 명이 왔나"보다 "무엇을 골랐나"가 답을 주는 자리</b>다 — 갈래를 어떻게 나눌지,
     * 어떤 입력이 실제로 쓰이는지, 직접 만들기가 어디서 시작되는지, AI가 만든 것 중 무엇이 받아들여지는지.
     * 분해는 모드와 무관하게 기간 안의 이벤트를 센다.
     */
    private static final List<Breakdown> BREAKDOWNS = List.of(
            new Breakdown("add_action_selected", "action"),
            new Breakdown("import_submitted", "source"),
            new Breakdown("manual_event_created", "entry"),
            new Breakdown("proposal_accepted", "kind"));

    private final FunnelRepository funnel;

    public Funnel of(MetricWindow window) {
        return of(window, FunnelMode.INDEPENDENT, EventFilter.none());
    }

    public Funnel of(MetricWindow window, FunnelMode mode, EventFilter filter) {
        return new Funnel(
                window,
                mode,
                filter,
                funnel.countSteps(STEPS, window, mode, filter),
                BREAKDOWNS.stream()
                        .map(breakdown -> new FunnelBreakdown(
                                breakdown.name(),
                                breakdown.key(),
                                funnel.breakDownBy(breakdown.name(), breakdown.key(), window, filter)))
                        .toList());
    }

    private record Breakdown(String name, String key) {}
}
