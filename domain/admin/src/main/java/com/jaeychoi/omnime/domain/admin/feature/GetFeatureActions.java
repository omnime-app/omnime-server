package com.jaeychoi.omnime.domain.admin.feature;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelBreakdown;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 기능별 행동 — 일정 성격, 하위 작업, 제안, 예정, 장소, 들어오는 길, 설정·연결, 업데이트.
 *
 * <p>탭별 행동과 나눈 이유는 묻는 것이 다르기 때문이다. 탭별 행동은 "이 탭에서 무엇을 하나"이고
 * 이것은 "이 기능을 쓰나, 쓰다 어디서 멈추나"다. 성격 바꾸기나 하위 작업은 여러 탭에서 열리므로
 * 탭으로 묶으면 한 기능이 여러 자리로 흩어진다.
 *
 * <p>세는 방법은 퍼널의 독립 모드와 같고 포트도 같다 — 같은 이벤트를 두 질의가 다르게 세면 두 화면의
 * 숫자가 어긋난다. <b>이벤트와 쪼갤 속성 키를 서버가 든다.</b> 콘솔은 받은 순서대로 그린다.
 *
 * <p>속성 값은 저장된 그대로 쪼갠다. {@code proposal_accepted.kind}에는 옛 빌드의 {@code addSteps}와 새
 * 빌드의 {@code add_steps}가 함께 있고, 둘을 같은 것으로 읽는 일은 콘솔의 이름표가 한다 — 여기서 합치면
 * 어느 빌드에서 온 것인지가 사라진다.
 */
@RequiredArgsConstructor
public class GetFeatureActions {

    private static final List<Action> ACTIONS = List.of(
            new Action("schedule_type", "event_check_toggled", List.of("category_type", "done", "from")),
            new Action("schedule_type", "category_created", List.of("category_type")),
            new Action("schedule_type", "category_type_changed", List.of("from_type", "to_type", "affected_bucket")),
            new Action("schedule_type", "category_type_change_cancelled", List.of("from_type", "to_type")),
            new Action("schedule_type", "category_type_guide_opened", List.of("current_type")),
            new Action("schedule_type", "category_type_guide_chosen", List.of("from_type", "to_type")),
            new Action("schedule_type", "challenge_stopped", List.of("total_bucket", "streak_bucket")),
            new Action("steps", "step_suggestion_requested", List.of("outcome")),
            new Action("steps", "step_suggestion_declined", List.of()),
            new Action("steps", "event_step_toggled", List.of("done")),
            new Action("steps", "event_steps_edited", List.of("count_bucket")),
            new Action("proposals", "proposal_accepted", List.of("kind", "surface", "category_source", "bulk")),
            new Action("proposals", "proposal_rejected", List.of("kind")),
            new Action("proposals", "proposal_detail_opened", List.of("kind", "layout")),
            new Action("proposals", "proposal_resolved_elsewhere", List.of("kind", "action")),
            new Action("proposals", "import_retried", List.of("from", "outcome")),
            new Action("upcoming", "overdue_section_toggled", List.of("collapsed")),
            new Action("upcoming", "event_opened", List.of("from")),
            // 일정 상세의 장소를 눌러 밖으로 나간 길(네이버 지도 앱·웹, Apple 지도, 복사, 웹 주소). 네이버 말고 다른
            // 지도를 얼마나 찾는지 보고 "기본 지도 고르기"를 둘지 정한다.
            new Action("location", "location_opened", List.of("target")),
            new Action("entry", "widget_opened", List.of("target")),
            new Action("entry", "search_opened", List.of("from_tab", "layout")),
            new Action("entry", "add_action_selected", List.of("action", "surface", "via")),
            new Action("settings", "calendar_import_connected", List.of("provider", "result")),
            new Action("settings", "calendar_import_disconnected", List.of("provider")),
            new Action("settings", "calendar_import_synced", List.of("provider", "result")),
            new Action("settings", "timezone_changed", List.of("mode")),
            new Action("update", "update_required_shown", List.of("current")),
            new Action("update", "update_prompt_answered", List.of("choice")),
            new Action("update", "update_store_opened", List.of("from")));

    private final FunnelRepository events;

    public FeatureActions of(MetricWindow window, EventFilter filter) {
        List<FunnelStep> counts = events.countSteps(
                ACTIONS.stream()
                        .map(action -> FunnelStepDefinition.single(action.name()))
                        .toList(),
                window,
                FunnelMode.INDEPENDENT,
                filter);
        Map<String, List<FeatureAction>> groups = new LinkedHashMap<>();
        for (int i = 0; i < ACTIONS.size(); i++) {
            Action action = ACTIONS.get(i);
            FunnelStep count = counts.get(i);
            groups.computeIfAbsent(action.group(), ignored -> new ArrayList<>())
                    .add(new FeatureAction(
                            action.name(),
                            count.users(),
                            count.events(),
                            action.keys().stream()
                                    .map(key -> new FunnelBreakdown(
                                            action.name(),
                                            key,
                                            count.events() == 0
                                                    ? List.of()
                                                    : events.breakDownBy(action.name(), key, window, filter)))
                                    .toList()));
        }
        return new FeatureActions(
                window,
                filter,
                groups.entrySet().stream()
                        .map(entry -> new FeatureActionGroup(entry.getKey(), List.copyOf(entry.getValue())))
                        .toList());
    }

    private record Action(String group, String name, List<String> keys) {}
}
