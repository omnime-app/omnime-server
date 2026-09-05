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

    /**
     * <b>좁아지는 길만 단계로 둔다.</b> 앞 단계를 지난 사람의 일부가 다음 단계에 오는 관계라야 두
     * 숫자의 차이가 이탈이 된다.
     *
     * <p>그래서 {@code add_action_dismissed}(고르지 않고 닫음)와 {@code proposal_rejected}(제안 거절)는
     * 여기 없다. 둘은 어떤 단계의 <b>형제</b>이지 다음 단계가 아니라, 나란히 그리면 70과 30이 위아래로
     * 놓여 마치 30이 70에서 더 좁아진 것처럼 읽힌다. 두 이벤트는 원장에 그대로 쌓이고 있으므로
     * 콘솔에 그것을 놓을 자리가 생기면 그때 함께 내보낸다.
     */
    private static final List<String> STEPS =
            List.of("add_button_expanded", "add_action_selected", "import_submitted", "proposal_accepted");

    /**
     * 쪼개 볼 축. <b>"몇 명이 왔나"보다 "무엇을 골랐나"가 답을 주는 자리</b>가 이 셋이다 — 갈래를
     * 어떻게 나눌지, 어떤 입력이 실제로 쓰이는지, AI가 만든 것 중 무엇이 받아들여지는지.
     */
    private static final List<Breakdown> BREAKDOWNS = List.of(
            new Breakdown("add_action_selected", "action"),
            new Breakdown("import_submitted", "source"),
            new Breakdown("proposal_accepted", "kind"));

    private final FunnelRepository funnel;

    public Funnel of(MetricWindow window) {
        return new Funnel(
                window,
                funnel.countSteps(STEPS, window),
                BREAKDOWNS.stream()
                        .map(breakdown -> new FunnelBreakdown(
                                breakdown.name(),
                                breakdown.key(),
                                funnel.breakDownBy(breakdown.name(), breakdown.key(), window)))
                        .toList());
    }

    private record Breakdown(String name, String key) {}
}
