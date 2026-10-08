package com.jaeychoi.omnime.domain.admin.behavior;

import java.util.ArrayList;
import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 분석 › 모임. 만들기·참여는 앞 단계를 모두 거친 사람만 세는 퍼널({@link BehaviorEventRepository#countCumulative})에 서버 표의 마지막
 * 단계를 붙인다. 일정 조율은 만드는 사람과 답하는 사람이 달라 단계마다 따로 센다. 이벤트 이름은 앱이 한 번 내보낸 뒤 바꾸지 않는다(기획 4절).
 */
@RequiredArgsConstructor
public class GetTeamFunnels {

    static final List<BehaviorStep> CREATE = List.of(
            BehaviorStep.where("together_viewed", "tab_viewed", "tab", "together"),
            BehaviorStep.of("create_started", "team_create_started"),
            BehaviorStep.of("created", "team_created"),
            BehaviorStep.of("invite_shared", "team_invite_shared"));

    static final List<BehaviorStep> JOIN = List.of(
            BehaviorStep.where("invite_resolved", "team_invite_resolved", "result", "ok"),
            BehaviorStep.of("join_tapped", "team_join_tapped"),
            BehaviorStep.anyOf("joined_or_requested", "team_joined", "team_join_requested"));

    static final List<FunnelStepDefinition> TIME_POLLS = List.of(
            FunnelStepDefinition.single("time_poll_created"),
            FunnelStepDefinition.single("time_poll_answered"),
            FunnelStepDefinition.single("time_poll_decided"));

    private final BehaviorEventRepository events;
    private final FunnelRepository funnels;
    private final TeamFunnelServerCounts server;

    public TeamFunnels of(MetricWindow window, EventFilter filter) {
        List<FunnelStep> create = new ArrayList<>(events.countCumulative(CREATE, window, filter));
        long firstMember = server.ownersWithFirstMember(window, filter.excludeTestUsers());
        create.add(new FunnelStep("server_first_member_joined", firstMember, firstMember));
        List<FunnelStep> join = new ArrayList<>(events.countCumulative(JOIN, window, filter));
        long approved = server.approvedApplicants(window, filter.excludeTestUsers());
        join.add(new FunnelStep("server_approved", approved, approved));
        FunnelStep created = funnels.countSteps(
                        List.of(FunnelStepDefinition.single("team_schedule_created")),
                        window,
                        FunnelMode.INDEPENDENT,
                        filter)
                .getFirst();
        return new TeamFunnels(
                window,
                filter,
                FunnelStep.withRates(create),
                FunnelStep.withRates(join),
                funnels.breakDownBy("team_invite_resolved", "result", window, filter),
                created,
                funnels.breakDownBy("team_schedule_responded", "action", window, filter),
                FunnelStep.withRates(funnels.countSteps(TIME_POLLS, window, FunnelMode.INDEPENDENT, filter)),
                funnels.breakDownBy("time_poll_managed", "action", window, filter));
    }
}
