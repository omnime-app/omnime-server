package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.assistant.tool.TurnDevice;

import lombok.RequiredArgsConstructor;

/**
 * 지금 설정과 고를 수 있는 값 — 계정 몫(알림·Omni 일정 변환·시간대·이름)은 서버의 값, 기기 몫은 이번 말의 기기 문맥이다. 기기 문맥이
 * 없으면 기기 몫은 모른다({@code UNKNOWN})고 한다. 칸 이름은 {@code propose_settings}의 칸 이름과 같다 — 읽은 값을 그대로 고쳐
 * 넘기게("글자 좀 크게"는 지금 단계 + 1).
 */
@RequiredArgsConstructor
public final class GetSettingsTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "get_settings",
            "The user's current settings (notifications, automatic adding, time zone, name; and this phone's theme, "
                    + "text size, week start, weekend colors, holidays, time zone following) and the values they can "
                    + "be set to.",
            List.of(),
            "설정 보는 중");

    private final SettingsDesk desk;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        SettingsDesk.Account account = desk.accountOf(context.principal().userId());
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("account", accountOf(account));
        Optional<TurnDevice.Settings> device = context.device().flatMap(TurnDevice::settings);
        notes.put("device", device.<Object>map(GetSettingsTool::deviceOf).orElse("UNKNOWN"));
        notes.put("choices", choices());
        return new ToolOutput(List.of(), notes);
    }

    private static Map<String, Object> accountOf(SettingsDesk.Account account) {
        Map<String, Object> notifications = new LinkedHashMap<>();
        SettingsDesk.BRANCHES.forEach(
                branch -> notifications.put(branch.param(), branch.value().apply(account.notifications())));
        Map<String, Object> sources = new LinkedHashMap<>();
        SettingsDesk.SOURCES
                .keySet()
                .forEach(source -> sources.put(
                        source, account.overrideOf(source).map(Enum::name).orElse("DEFAULT")));
        Map<String, Object> automation = new LinkedHashMap<>();
        automation.put("default", account.automation().defaultMode().name());
        automation.put("sources", sources);
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("notifications", notifications);
        fields.put("automation", automation);
        fields.put("timezone", account.timezone().getId());
        fields.put("name", account.nickname());
        return fields;
    }

    static Map<String, Object> deviceOf(TurnDevice.Settings settings) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("theme", settings.themeId());
        fields.put("text_step", settings.textStep());
        fields.put("week_start", settings.weekStart().name());
        fields.put(
                "colored_weekends",
                settings.coloredWeekends().stream().sorted().map(Enum::name).toList());
        fields.put("holidays_visible", settings.holidaysVisible());
        fields.put("timezone_follows_device", settings.timezoneFollowsDevice());
        return fields;
    }

    private Map<String, Object> choices() {
        Map<String, Object> choices = new LinkedHashMap<>();
        Map<String, String> themes = new LinkedHashMap<>();
        desk.themes().forEach(theme -> themes.put(theme.id(), theme.name()));
        choices.put("themes", themes);
        choices.put("sources", SettingsDesk.SOURCES);
        choices.put("text_step", "0 smallest .. 6 largest");
        return choices;
    }
}
