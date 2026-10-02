package com.jaeychoi.omnime.domain.admin.feature;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.admin.behavior.BehaviorEventRepository;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 사용 행동 › 기능 선택. "무엇을 고르나"를 한 줄로 늘어놓고 사람 수가 많은 순으로 준다 — 묶음별로 보는 기능 사용과 달리 기능끼리
 * 견주는 화면이다. 항목은 {@link BehaviorFeature#all()}.
 *
 * <p>이벤트는 기능 사용·퍼널과 같은 포트로 센다. 서버 기록 항목은 기능 사용과 같은 포트다. 앱 버전·기기 필터는 이벤트 항목에만
 * 걸리고, 시험 계정 빼기는 전부에 걸린다. 분모 {@code activeUsers}는 기간 안에 앱 이벤트를 보낸 사람이다.
 */
@RequiredArgsConstructor
public class GetBehaviorFeatures {

    private final FunnelRepository events;
    private final FeatureUsageRepository server;
    private final BehaviorEventRepository behavior;

    public BehaviorFeatures of(MetricWindow window, EventFilter filter) {
        Map<String, FunnelStep> byEvent = events
                .countSteps(
                        BehaviorFeature.all().stream()
                                .filter(feature -> feature.server().isEmpty())
                                .map(feature -> FunnelStepDefinition.single(feature.key()))
                                .toList(),
                        window,
                        FunnelMode.INDEPENDENT,
                        filter)
                .stream()
                .collect(Collectors.toMap(FunnelStep::name, Function.identity(), (left, right) -> left));
        long activeUsers = behavior.activeUsers(window, filter);

        List<BehaviorFeatureItem> items = BehaviorFeature.all().stream()
                .map(feature -> {
                    long users;
                    long count;
                    if (feature.server().isPresent()) {
                        FeatureItem counted = server.count(feature.server().get(), window, filter.excludeTestUsers());
                        users = counted.users();
                        count = counted.count();
                    } else {
                        FunnelStep step = byEvent.getOrDefault(feature.key(), new FunnelStep(feature.key(), 0, 0));
                        users = step.users();
                        count = step.events();
                    }
                    return new BehaviorFeatureItem(
                            feature.key(),
                            feature.group(),
                            feature.source(),
                            users,
                            count,
                            activeUsers == 0 ? 0 : (double) users / activeUsers);
                })
                .sorted(Comparator.comparingLong(BehaviorFeatureItem::users)
                        .reversed()
                        .thenComparing(Comparator.comparingLong(BehaviorFeatureItem::count)
                                .reversed())
                        .thenComparing(BehaviorFeatureItem::key))
                .toList();
        return new BehaviorFeatures(window, filter, behavior.measuredSince(), activeUsers, items);
    }
}
