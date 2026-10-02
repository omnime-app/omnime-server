package com.jaeychoi.omnime.domain.admin.settings;

import com.jaeychoi.omnime.domain.admin.behavior.BehaviorEventRepository;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 사용 행동 › 설정 선택. 설정 화면에 누가 들어와 무엇을 열고 무엇을 바꿨나, 지금 무엇을 쓰나.
 *
 * <ul>
 *   <li>{@code activeUsers} — 기간 안에 앱 이벤트를 보낸 사람.
 *   <li>{@code settingsVisitors} — 설정 탭을 봤거나({@code tab_viewed.tab=settings}) 설정 항목에 들어간 사람.
 *   <li>{@code opened} — {@code settings_item_opened.item}별.
 *   <li>{@code changed} — 외관({@code appearance_changed.changed}를 쉼표로 나눈 {@code theme}·{@code week_start}·
 *       {@code holidays}·{@code weekend_colors}·{@code event_text_step}·{@code scheme}), {@code timezone}
 *       ({@code timezone_changed}), {@code calendar_sync}(바깥 캘린더 연결에 성공한 {@code calendar_import_connected.result=ok}와
 *       끊은 {@code calendar_import_disconnected}). "지금 가져오기"는 설정을 바꾼 것이 아니라 넣지 않는다.
 *   <li>{@code changers} — {@code changed}에 든 사람.
 *   <li>{@code current.themes} — 기간 안 사람마다 마지막 {@code app_foregrounded.theme}.
 *   <li>{@code current.automationModes} — 지금의 {@code automation_settings.default_mode}(기간과 무관). 설정 화면을 열기만 해도
 *       기본값이 저장되므로 고른 값과 깔린 값이 섞여 있다. 행이 없는 사람은 들지 않는다.
 *   <li>{@code current.notifications} — 지금의 알림 설정(기간과 무관). 키는 {@code push}·{@code connected_source}·
 *       {@code requested_analysis}·{@code event_reminder}·{@code held_request}·{@code marketing_push}·
 *       {@code shared_challenge}이고 이 순서다.
 *   <li>{@code inquiries} — 기간 안에 들어온 문의의 종류별 수.
 * </ul>
 */
@RequiredArgsConstructor
public class GetBehaviorSettings {

    private final SettingsBehaviorRepository settings;
    private final BehaviorEventRepository events;

    public BehaviorSettings of(MetricWindow window, EventFilter filter) {
        return new BehaviorSettings(
                window,
                filter,
                events.measuredSince(),
                events.activeUsers(window, filter),
                settings.settingsVisitors(window, filter),
                settings.changers(window, filter),
                settings.opened(window, filter),
                settings.changed(window, filter),
                new CurrentSettings(
                        settings.themes(window, filter),
                        settings.automationModes(filter.excludeTestUsers()),
                        settings.notifications(filter.excludeTestUsers())),
                settings.inquiries(window, filter.excludeTestUsers()));
    }
}
