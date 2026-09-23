package com.jaeychoi.omnime.domain.admin.usage;

import java.util.List;
import java.util.stream.IntStream;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelBreakdown;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 탭별 행동. 세는 방법은 퍼널의 독립 모드와 같으므로 같은 포트를 쓴다 — 같은 이벤트를 두 질의가 다르게
 * 세면 두 화면의 숫자가 어긋난다.
 *
 * <p><b>이벤트와 쪼갤 속성 키를 서버가 든다.</b> 콘솔은 받은 순서대로 그린다.
 */
@RequiredArgsConstructor
public class GetTabActions {

    /**
     * 자리는 앱에서 그 이벤트를 보내는 화면이 어느 탭에 붙어 있는지로 정한다. 일정 상세(열기·수정·삭제·출처
     * 보기)는 어느 탭에서든 열리므로 common이다. 검색도 common이다 — 처음에는 캘린더 탭 머리에만 있었지만
     * 지금은 모든 탭의 머리줄에 있어서, 어느 탭에서 검색했는지는 {@code from_tab} 분해가 말한다.
     */
    private static final List<Action> ACTIONS = List.of(
            new Action("common", "event_opened", List.of("from")),
            new Action("common", "event_edited", List.of("from", "is_ai_created")),
            new Action("common", "event_deleted", List.of("from", "is_ai_created")),
            new Action("common", "undo_used", List.of("action")),
            new Action("common", "source_evidence_opened", List.of()),
            new Action("common", "notification_opened", List.of("type")),
            new Action("common", "search_used", List.of("from_tab", "result_count_bucket")),
            new Action("calendar", "calendar_mode_changed", List.of("mode")),
            new Action("calendar", "calendar_day_selected", List.of("event_count_bucket")),
            new Action("calendar", "event_moved", List.of()),
            new Action("inbox", "inbox_viewed", List.of("pending_count_bucket")),
            new Action("inbox", "request_history_opened", List.of()),
            new Action("settings", "settings_item_opened", List.of("item")));

    private final FunnelRepository events;

    public TabActions of(MetricWindow window, EventFilter filter) {
        List<FunnelStep> counts = events.countSteps(
                ACTIONS.stream()
                        .map(action -> FunnelStepDefinition.single(action.name()))
                        .toList(),
                window,
                FunnelMode.INDEPENDENT,
                filter);
        return new TabActions(
                window,
                filter,
                IntStream.range(0, ACTIONS.size())
                        .mapToObj(i -> {
                            Action action = ACTIONS.get(i);
                            FunnelStep count = counts.get(i);
                            return new TabAction(
                                    action.tab(),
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
                                            .toList());
                        })
                        .toList());
    }

    private record Action(String tab, String name, List<String> keys) {}
}
