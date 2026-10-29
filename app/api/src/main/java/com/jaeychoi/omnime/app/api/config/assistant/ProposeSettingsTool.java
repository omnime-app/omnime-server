package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.DayOfWeek;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.UnknownInputSourceKeyException;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.assistant.tool.TurnDevice;
import com.jaeychoi.omnime.domain.moderation.word.ContentFilter;
import com.jaeychoi.omnime.domain.user.account.ChangeNickname;
import com.jaeychoi.omnime.domain.user.account.ChangeUserTimezone;
import com.jaeychoi.omnime.domain.user.account.InvalidNicknameException;
import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.UnknownTimezoneException;
import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettingsUpdate;
import com.jaeychoi.omnime.domain.user.automation.InputSourceKey;
import com.jaeychoi.omnime.domain.user.automation.UpdateAutomationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsUpdate;
import com.jaeychoi.omnime.domain.user.notification.UpdateNotificationSettings;

import lombok.RequiredArgsConstructor;

/**
 * 설정 바꾸기 카드(2026-10-29 기획 "Omni로 설정 바꾸기", Q2: 설정은 전부 확인 카드). 한 카드가 계정 몫과 기기 몫을 함께 바꾼다 — 바뀌는
 * 칸만 싣는다.
 *
 * <p><b>값 검사는 지시문이 아니라 여기서 한다.</b> 앱 설정 화면이 고를 수 있는 값만 받는다(알림 여섯 갈래·자동/확인·지역 시간대·
 * 50자 이름·테마 목록·글자 크기 0~6·주 시작 월/일·주말 토/일·켜기/끄기). 마케팅 수신은 칸이 없다 — 관문이 모르는 칸으로 거절한다.
 * 이름은 앱의 이름 바꾸기와 같은 모양·금칙어 검사를 지난다.
 *
 * <ul>
 *   <li>기기 몫은 이번 말에 기기 문맥이 있을 때만 — 없으면 지금 값을 몰라 카드를 만들지 않는다({@code NO_DEVICE_CONTEXT})
 *   <li>말한 값이 모두 지금 값과 같으면 카드를 만들지 않는다({@code ALREADY_SET})
 *   <li>폰 시간대를 따라가는 중에 시간대를 바꾸면 따라가기도 끈다 — 켜 둔 채면 앱이 다음에 폰 시간대로 되돌린다
 *   <li>푸시 전체를 다시 켜면 갈래가 모두 켜진다(설정 화면과 같은 규칙, {@link NotificationSettings#patching}) — 카드가 그 결과를 보인다
 * </ul>
 *
 * <p>누르면 계정 몫을 설정 화면이 쓰는 것과 같은 유스케이스로 <b>누른 사람</b>으로 다시 검사하며 바꾼다. 기기 몫은 앱이 확인을 보내기
 * 전에 그 폰에서 바꾸고, 서버는 카드를 끝냄으로 남기기만 한다.
 */
@RequiredArgsConstructor
public final class ProposeSettingsTool implements AgentTool, ActionHandler {
    static final String KIND = "settings";

    /** 알림 미리보기의 때 — 마케팅 칸을 건드리지 않아 동의 시각이 쓰이지 않는다. */
    private static final Instant UNUSED = Instant.EPOCH;

    private static final String NONE = "NONE";
    private static final String DEFAULT = "DEFAULT";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_settings",
            "Propose changing the user's settings: notifications, automatic adding, time zone, name, and on this phone "
                    + "the theme, text size, week start, weekend colors, holidays and following the phone's time zone. "
                    + "Give only what the user asked; one card may change several. The user confirms it on a card.",
            List.of(
                    ToolParam.flag("push", "all push notifications on (true) or off (false)"),
                    ToolParam.flag("requested_analysis", "notifications when a requested analysis is done"),
                    ToolParam.flag("event_reminder", "schedule reminders, for every schedule"),
                    ToolParam.flag("held_request", "notifications about held requests (보관함)"),
                    ToolParam.flag("shared_challenge", "notifications about shared challenges"),
                    ToolParam.flag("team", "group (모임) notifications"),
                    ToolParam.optionalText(
                            "automation_default",
                            "AUTOMATIC adds found schedules by itself, MANUAL waits for the user to confirm"),
                    ToolParam.texts(
                            "automation_sources",
                            "per source, source=MODE: source text, image, share or voice; MODE AUTOMATIC, MANUAL or "
                                    + "DEFAULT (follow automation_default)"),
                    ToolParam.optionalText("timezone", "IANA region time zone such as America/New_York"),
                    ToolParam.optionalText("name", "new display name, up to 50 characters"),
                    ToolParam.optionalText("theme", "theme id from get_settings choices"),
                    ToolParam.optionalInteger("text_step", "text size 0 (smallest) to 6 (largest)"),
                    ToolParam.optionalText("week_start", "MONDAY or SUNDAY"),
                    ToolParam.texts("colored_weekends", "weekend days drawn in color: SATURDAY, SUNDAY, or NONE"),
                    ToolParam.flag("holidays_visible", "show public holidays on the calendar"),
                    ToolParam.flag("timezone_follows_device", "follow the phone's time zone")),
            "설정 바꾸기 준비 중");

    /** 기기 몫의 칸. 하나라도 말하면 기기 문맥이 있어야 한다. */
    private static final List<String> DEVICE_PARAMS = List.of(
            "theme", "text_step", "week_start", "colored_weekends", "holidays_visible", "timezone_follows_device");

    private final SettingsDesk desk;
    private final ContentFilter words;
    private final UpdateNotificationSettings updateNotifications;
    private final UpdateAutomationSettings updateAutomation;
    private final ChangeUserTimezone changeTimezone;
    private final ChangeNickname changeNickname;
    private final Supplier<PendingActions> actions;
    private final ObjectMapper json;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public boolean proposes() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        boolean saysDevice = DEVICE_PARAMS.stream().anyMatch(param -> said(input, param));
        boolean saysAccount = SettingsDesk.BRANCHES.stream().anyMatch(branch -> said(input, branch.param()))
                || said(input, "automation_default")
                || said(input, "automation_sources")
                || said(input, "timezone")
                || said(input, "name");
        if (!saysDevice && !saysAccount) {
            throw ToolRejectedException.invalidInput("give at least one setting to change");
        }
        if (input.text("timezone").isPresent()
                && input.bool("timezone_follows_device").orElse(false)) {
            throw ToolRejectedException.invalidInput(
                    "a time zone and following the phone's time zone do not go together");
        }
        Optional<TurnDevice.Settings> device = context.device().flatMap(TurnDevice::settings);
        if (saysDevice && device.isEmpty()) {
            return ToolOutput.note("not_proposed", SettingsDesk.NO_DEVICE_CONTEXT);
        }
        Optional<String> name = input.text("name").map(ProposeSettingsTool::nicknameOf);
        if (name.isPresent() && !words.allows(name.get())) {
            return ToolOutput.note("not_proposed", SettingsDesk.NOT_ALLOWED);
        }

        SettingsDesk.Account now = desk.accountOf(context.principal().userId());
        Card card = new Card(json);
        notifications(input, now, card);
        automation(input, now, card);
        input.text("timezone").map(String::strip).ifPresent(zone -> {
            if (!SettingsDesk.isRegionZone(zone)) {
                throw ToolRejectedException.invalidInput("timezone must be an IANA region name like America/New_York");
            }
            if (!zone.equals(now.timezone().getId())) {
                card.account.put("timezone", zone);
                card.row(
                        SettingsDesk.SECTION_TIMEZONE,
                        "timezone",
                        "시간대",
                        now.timezone().getId(),
                        zone);
            }
        });
        name.filter(value -> !value.equals(now.nickname())).ifPresent(value -> {
            card.account.put("nickname", value);
            card.row(SettingsDesk.SECTION_PROFILE, "nickname", "이름", now.nickname(), value);
        });
        device.ifPresent(current -> device(input, current, card));
        // 폰 시간대를 따라가는 중이면 앱이 다음에 폰 시간대로 되돌린다 — 바꾼 시간대가 남게 따라가기를 함께 끈다.
        if (card.account.has("timezone")
                && device.map(TurnDevice.Settings::timezoneFollowsDevice).orElse(false)
                && !card.device.has("timezoneFollowsDevice")) {
            card.device.put("timezoneFollowsDevice", false);
            card.row(
                    SettingsDesk.SECTION_TIMEZONE,
                    "device.timezoneFollowsDevice",
                    "시스템 설정 따르기",
                    SettingsDesk.onOff(true),
                    SettingsDesk.onOff(false));
        }
        if (card.rows.isEmpty()) {
            return ToolOutput.note("not_proposed", SettingsDesk.ALREADY_SET);
        }
        return ActionCards.offer(actions.get(), context, KIND, card.payload(), "설정을 바꿔요");
    }

    private static void notifications(ToolInput input, SettingsDesk.Account now, Card card) {
        ObjectNode asked = card.json.createObjectNode();
        for (SettingsDesk.Branch branch : SettingsDesk.BRANCHES) {
            input.bool(branch.param())
                    .filter(value -> value != branch.value().apply(now.notifications()))
                    .ifPresent(value -> asked.put(branch.field(), value));
        }
        if (asked.isEmpty()) {
            return;
        }
        NotificationSettings after = now.notifications()
                .patching(notificationUpdateOf(asked), UNUSED)
                .values();
        boolean branchTurnedOn = false;
        for (SettingsDesk.Branch branch : SettingsDesk.BRANCHES) {
            boolean before = branch.value().apply(now.notifications());
            boolean later = branch.value().apply(after);
            if (before != later) {
                card.row(
                        SettingsDesk.SECTION_NOTIFICATIONS,
                        "notifications." + branch.field(),
                        branch.label(),
                        SettingsDesk.onOff(before),
                        SettingsDesk.onOff(later));
                branchTurnedOn |= later && !branch.field().equals("pushEnabled");
            }
        }
        card.account.set("notifications", asked);
        // 푸시 전체가 꺼진 채 갈래를 켜면 받지 못한다 — 앱이 카드 아래에 한 줄로 알린다(설정 화면 문구와 같은 뜻).
        card.pushOff = branchTurnedOn && !after.pushEnabled();
    }

    private static void automation(ToolInput input, SettingsDesk.Account now, Card card) {
        ObjectNode asked = card.json.createObjectNode();
        input.text("automation_default").map(ProposeSettingsTool::modeOf).ifPresent(mode -> {
            AutomationMode before = now.automation().defaultMode();
            if (mode != before) {
                asked.put("defaultMode", mode.name());
                card.row(
                        SettingsDesk.SECTION_AUTOMATION,
                        "automation.defaultMode",
                        "기본 반영 방식",
                        SettingsDesk.modeName(before),
                        SettingsDesk.modeName(mode));
            }
        });
        Map<String, Optional<AutomationMode>> sources = new HashMap<>();
        for (String pair : input.texts("automation_sources")) {
            String[] parts = pair.split("=", 2);
            String source = parts[0].strip().toLowerCase(Locale.ROOT);
            if (parts.length != 2 || !SettingsDesk.SOURCES.containsKey(source)) {
                throw ToolRejectedException.invalidInput(
                        "automation_sources takes source=MODE with source one of " + SettingsDesk.SOURCES.keySet());
            }
            String mode = parts[1].strip().toUpperCase(Locale.ROOT);
            Optional<AutomationMode> after = mode.equals(DEFAULT) ? Optional.empty() : Optional.of(modeOf(mode));
            if (sources.put(source, after) != null) {
                throw ToolRejectedException.invalidInput("give each source once: " + source);
            }
        }
        ObjectNode overrides = card.json.createObjectNode();
        SettingsDesk.SOURCES.forEach((source, label) -> {
            if (!sources.containsKey(source)) {
                return;
            }
            Optional<AutomationMode> before = now.overrideOf(source);
            Optional<AutomationMode> after = sources.get(source);
            if (!before.equals(after)) {
                overrides.put(source, after.map(Enum::name).orElse(null));
                card.row(
                        SettingsDesk.SECTION_AUTOMATION,
                        "automation.sourceOverrides." + source,
                        label,
                        SettingsDesk.overrideName(before),
                        SettingsDesk.overrideName(after));
            }
        });
        if (!overrides.isEmpty()) {
            asked.set("sourceOverrides", overrides);
        }
        if (!asked.isEmpty()) {
            card.account.set("automation", asked);
        }
    }

    private void device(ToolInput input, TurnDevice.Settings now, Card card) {
        input.text("theme").map(String::strip).ifPresent(theme -> {
            if (desk.themeOf(theme).isEmpty()) {
                throw ToolRejectedException.invalidInput("theme must be one of "
                        + desk.themes().stream().map(SettingsDesk.Theme::id).toList());
            }
            if (!theme.equals(now.themeId())) {
                card.device.put("themeId", theme);
                card.row(
                        SettingsDesk.SECTION_DISPLAY,
                        "device.themeId",
                        "테마",
                        desk.themeName(now.themeId()),
                        desk.themeName(theme));
            }
        });
        input.integer("text_step").ifPresent(step -> {
            if (step < 0 || step > 6) {
                throw ToolRejectedException.invalidInput("text_step must be 0 to 6");
            }
            if (step != now.textStep()) {
                card.device.put("textStep", step.intValue());
                card.row(SettingsDesk.SECTION_DISPLAY, "device.textStep", "글자 크기", now.textStep() + "단계", step + "단계");
            }
        });
        input.text("week_start").map(ProposeSettingsTool::weekStartOf).ifPresent(day -> {
            if (day != now.weekStart()) {
                card.device.put("weekStart", day.name());
                card.row(
                        SettingsDesk.SECTION_DISPLAY,
                        "device.weekStart",
                        "주 시작 요일",
                        SettingsDesk.weekdayName(now.weekStart()),
                        SettingsDesk.weekdayName(day));
            }
        });
        if (said(input, "colored_weekends")) {
            Set<DayOfWeek> days = weekendsOf(input.texts("colored_weekends"));
            if (!days.equals(now.coloredWeekends())) {
                ArrayNode array = card.device.putArray("coloredWeekends");
                days.stream().sorted().forEach(day -> array.add(day.name()));
                card.row(
                        SettingsDesk.SECTION_DISPLAY,
                        "device.coloredWeekends",
                        "주말 색",
                        SettingsDesk.weekendsName(now.coloredWeekends()),
                        SettingsDesk.weekendsName(days));
            }
        }
        input.bool("holidays_visible")
                .filter(visible -> visible != now.holidaysVisible())
                .ifPresent(visible -> {
                    card.device.put("holidaysVisible", visible);
                    card.row(
                            SettingsDesk.SECTION_DISPLAY,
                            "device.holidaysVisible",
                            "공휴일 표시",
                            SettingsDesk.onOff(!visible),
                            SettingsDesk.onOff(visible));
                });
        input.bool("timezone_follows_device")
                .filter(follows -> follows != now.timezoneFollowsDevice())
                .ifPresent(follows -> {
                    card.device.put("timezoneFollowsDevice", follows);
                    card.row(
                            SettingsDesk.SECTION_TIMEZONE,
                            "device.timezoneFollowsDevice",
                            "시스템 설정 따르기",
                            SettingsDesk.onOff(!follows),
                            SettingsDesk.onOff(follows));
                });
    }

    @Override
    public String kind() {
        return KIND;
    }

    /**
     * 같은 칸들을 바꾸는 카드끼리 갈음한다("테마 다크로" → "아니 밝게로"). 다른 칸을 바꾸는 카드는 따로 기다린다 — 알림 카드와 테마 카드가
     * 서로를 닫지 않게.
     */
    @Override
    public Optional<String> targetOf(JsonNode payload) {
        TreeSet<String> fields = new TreeSet<>();
        JsonNode account = payload.path("account");
        account.path("notifications").fieldNames().forEachRemaining(field -> fields.add("notifications." + field));
        JsonNode automation = account.path("automation");
        if (automation.has("defaultMode")) {
            fields.add("automation.defaultMode");
        }
        automation
                .path("sourceOverrides")
                .fieldNames()
                .forEachRemaining(source -> fields.add("automation.sourceOverrides." + source));
        if (account.has("timezone")) {
            fields.add("timezone");
        }
        if (account.has("nickname")) {
            fields.add("nickname");
        }
        payload.path("device").fieldNames().forEachRemaining(field -> fields.add("device." + field));
        return Optional.of("settings=" + String.join(",", fields) + ";");
    }

    /**
     * 확인한 사람으로 계정 몫을 바꾼다 — 설정 화면이 쓰는 유스케이스 그대로, 그때의 값으로 다시 검사한다. 이름이 가장 잘 막히므로(금칙어·이미
     * 쓰는 이름) 먼저 바꾼다 — 막히면 아무것도 바뀌지 않은 채 카드가 기다림으로 돌아간다. 기기 몫은 앱이 이미 바꿨다.
     *
     * @return {@code accountChanged} — 계정 몫에서 실제로 바뀐 것이 있었나. 그사이 화면에서 같은 값이 됐으면 거짓이다
     */
    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        JsonNode account = payload.path("account");
        SettingsDesk.Account now = desk.accountOf(userId);
        boolean changed = false;
        if (account.hasNonNull("nickname")) {
            String name = account.get("nickname").asText();
            words.requireAllowed("nickname", name);
            if (!Nickname.of(name).value().equals(now.nickname())) {
                changeNickname.changeNickname(userId, name);
                changed = true;
            }
        }
        if (account.hasNonNull("timezone")) {
            String zone = account.get("timezone").asText();
            if (!SettingsDesk.isRegionZone(zone)) {
                throw new UnknownTimezoneException(zone);
            }
            if (!zone.equals(now.timezone().getId())) {
                changeTimezone.changeTimezone(userId, zone);
                changed = true;
            }
        }
        if (account.has("automation")) {
            AutomationSettingsUpdate update = automationUpdateOf(account.get("automation"));
            if (!now.automation().applying(update).equals(now.automation())) {
                updateAutomation.update(userId, update);
                changed = true;
            }
        }
        if (account.has("notifications")) {
            NotificationSettingsUpdate update = notificationUpdateOf(account.get("notifications"));
            if (!now.notifications().patching(update, UNUSED).values().equals(now.notifications())) {
                updateNotifications.update(userId, update);
                changed = true;
            }
        }
        return Optional.of(json.createObjectNode().put("accountChanged", changed));
    }

    private static NotificationSettingsUpdate notificationUpdateOf(JsonNode asked) {
        return new NotificationSettingsUpdate(
                flag(asked, "pushEnabled"),
                flag(asked, "requestedAnalysisEnabled"),
                flag(asked, "eventReminderEnabled"),
                flag(asked, "heldRequestEnabled"),
                null,
                null,
                flag(asked, "sharedChallengeEnabled"),
                flag(asked, "teamEnabled"));
    }

    /** 카드에 실린 출처를 다시 본다 — 고를 수 있는 문 넷 밖이면 설정 화면과 같은 400이다. */
    private static AutomationSettingsUpdate automationUpdateOf(JsonNode asked) {
        AutomationMode defaultMode = asked.hasNonNull("defaultMode")
                ? AutomationMode.valueOf(asked.get("defaultMode").asText())
                : null;
        Map<InputSourceKey, AutomationMode> overrides = null;
        if (asked.has("sourceOverrides")) {
            overrides = new HashMap<>();
            for (Map.Entry<String, JsonNode> entry :
                    asked.get("sourceOverrides").properties()) {
                if (!SettingsDesk.SOURCES.containsKey(entry.getKey())) {
                    throw new UnknownInputSourceKeyException(entry.getKey());
                }
                JsonNode mode = entry.getValue();
                overrides.put(
                        InputSourceKey.of(entry.getKey()),
                        mode == null || mode.isNull() ? null : AutomationMode.valueOf(mode.asText()));
            }
        }
        return new AutomationSettingsUpdate(defaultMode, overrides, null);
    }

    private static Boolean flag(JsonNode node, String field) {
        return node.hasNonNull(field) ? node.get(field).asBoolean() : null;
    }

    private static boolean said(ToolInput input, String param) {
        return input.text(param).isPresent() || !input.texts(param).isEmpty();
    }

    private static String nicknameOf(String name) {
        try {
            return Nickname.of(name).value();
        } catch (InvalidNicknameException wrong) {
            throw ToolRejectedException.invalidInput("name must be 1 to 50 characters");
        }
    }

    private static AutomationMode modeOf(String mode) {
        try {
            return AutomationMode.valueOf(mode.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException wrong) {
            throw ToolRejectedException.invalidInput("a mode is AUTOMATIC or MANUAL");
        }
    }

    private static DayOfWeek weekStartOf(String day) {
        String value = day.strip().toUpperCase(Locale.ROOT);
        if (value.equals("MONDAY")) {
            return DayOfWeek.MONDAY;
        }
        if (value.equals("SUNDAY")) {
            return DayOfWeek.SUNDAY;
        }
        throw ToolRejectedException.invalidInput("week_start must be MONDAY or SUNDAY");
    }

    private static Set<DayOfWeek> weekendsOf(List<String> values) {
        Set<String> said = values.stream()
                .map(value -> value.strip().toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());
        if (said.equals(Set.of(NONE))) {
            return Set.of();
        }
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (String value : said) {
            switch (value) {
                case "SATURDAY" -> days.add(DayOfWeek.SATURDAY);
                case "SUNDAY" -> days.add(DayOfWeek.SUNDAY);
                default -> throw ToolRejectedException.invalidInput(
                        "colored_weekends takes SATURDAY and SUNDAY, or NONE alone");
            }
        }
        return Set.copyOf(days);
    }

    /** 만드는 중인 카드 — 계정 몫·기기 몫·보일 줄. */
    private static final class Card {
        private final ObjectMapper json;
        private final ObjectNode account;
        private final ObjectNode device;
        private final ArrayNode rows;
        private boolean pushOff;

        Card(ObjectMapper json) {
            this.json = json;
            this.account = json.createObjectNode();
            this.device = json.createObjectNode();
            this.rows = json.createArrayNode();
        }

        void row(String section, String key, String field, String before, String after) {
            rows.addObject()
                    .put("section", section)
                    .put("key", key)
                    .put("field", field)
                    .put("before", before)
                    .put("after", after);
        }

        /**
         * 실행 값은 {@code account}·{@code device}이고, 앱은 {@code shown}만 받는다 — 보일 줄과 함께 기기에서 바꿀 값({@code device}),
         * 바뀐 뒤 다시 읽을 화면을 가르는 계정 몫({@code account})을 같은 모양으로 싣는다.
         */
        ObjectNode payload() {
            ObjectNode payload = json.createObjectNode();
            payload.set("account", account);
            payload.set("device", device);
            ObjectNode shown = payload.putObject("shown");
            shown.set("rows", rows);
            shown.set("account", account.deepCopy());
            shown.set("device", device.deepCopy());
            shown.put("pushOff", pushOff);
            return payload;
        }
    }
}
