package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentLimits;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.InMemoryConversationRefs;
import com.jaeychoi.omnime.domain.assistant.InMemoryPendingActionStore;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCallOutcome;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolResult;
import com.jaeychoi.omnime.domain.assistant.tool.TurnDevice;
import com.jaeychoi.omnime.domain.moderation.word.ContentFilter;
import com.jaeychoi.omnime.domain.moderation.word.InMemoryBannedWords;
import com.jaeychoi.omnime.domain.theme.ColorTheme;
import com.jaeychoi.omnime.domain.theme.ListColorThemes;
import com.jaeychoi.omnime.domain.theme.ThemeBrightness;
import com.jaeychoi.omnime.domain.theme.ThemeColors;
import com.jaeychoi.omnime.domain.theme.ThemeTier;
import com.jaeychoi.omnime.domain.user.account.ChangeNickname;
import com.jaeychoi.omnime.domain.user.account.ChangeUserTimezone;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.NicknameAlreadyTakenException;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.InMemoryAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.UpdateAutomationSettings;
import com.jaeychoi.omnime.domain.user.consent.InMemoryUserConsents;
import com.jaeychoi.omnime.domain.user.notification.GetNotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.InMemoryNotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsUpdate;
import com.jaeychoi.omnime.domain.user.notification.UpdateNotificationSettings;

/**
 * Omni의 설정 도구가 앱 설정 화면보다 더 하지 못하는지 — 화면에 없는 값·마케팅 수신은 거절하고, 같은 값이면 카드를 만들지 않고, 기기 문맥
 * 없이는 기기 설정을 바꾸지 않는다. 누르면 설정 화면의 유스케이스로 그때 다시 검사하며 바꾼다(2026-10-29 기획 "Omni로 설정 바꾸기").
 */
class SettingsToolsTest {
    private static final AgentDefinition SCHEDULE = new AgentDefinition(
            "schedule",
            "agent-schedule",
            Set.of("get_settings", "propose_settings"),
            new AgentLimits(5, 4, 8, 4000),
            true);
    private static final ColorTheme LATTE = new ColorTheme(
            "latte",
            "라테",
            ThemeBrightness.LIGHT,
            ThemeTier.FREE,
            10,
            new ThemeColors(
                    "#FBF7EF", "#FFFDF8", "#EFE7DA", "#3B2F25", "#7D6D5C", "#A79886", "#E6DCCB", "#7A4A2B", "#5E3820",
                    "#FFFFFF", "#BA5139", "#3F6FB0"));
    private static final ColorTheme MIDNIGHT =
            new ColorTheme("midnight", "자정", ThemeBrightness.DARK, ThemeTier.PLUS, 20, LATTE.colors());
    private static final TurnDevice.Settings PHONE = new TurnDevice.Settings(
            "standard", 3, DayOfWeek.MONDAY, Set.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), true, true);

    private final ObjectMapper json = new ObjectMapper();
    private final InMemoryConversationRefs refs = new InMemoryConversationRefs();
    private final UUID me = UUID.randomUUID();
    private final UUID conversation = UUID.randomUUID();
    private final InMemoryUsers users = InMemoryUsers.with(new User(me, Nickname.of("재이"), ZoneId.of("Asia/Seoul")));
    private final InMemoryNotificationSettings notifications = new InMemoryNotificationSettings();
    private final InMemoryAutomationSettings automation = new InMemoryAutomationSettings();
    private final InMemoryPendingActionStore store = new InMemoryPendingActionStore();
    private final ContentFilter words =
            new ContentFilter(new InMemoryBannedWords().with("바보"), Duration.ofMinutes(5), Clock.systemUTC());
    private final UpdateNotificationSettings updateNotifications =
            new UpdateNotificationSettings(users, notifications, new InMemoryUserConsents(), Clock.systemUTC());
    private final SettingsDesk desk = new SettingsDesk(
            new GetNotificationSettings(users, notifications),
            new GetAutomationSettings(users, automation),
            new GetUserProfile(users),
            new ListColorThemes(() -> List.of(LATTE, MIDNIGHT)));
    private final AtomicReference<PendingActions> actions = new AtomicReference<>();
    private final ProposeSettingsTool propose = new ProposeSettingsTool(
            desk,
            words,
            updateNotifications,
            new UpdateAutomationSettings(users, automation),
            new ChangeUserTimezone(users),
            new ChangeNickname(users),
            actions::get,
            json);

    {
        actions.set(new PendingActions(store, List.of(propose), Clock.systemUTC(), Duration.ofHours(24)));
    }

    private ToolResult call(String name, String arguments, Optional<TurnDevice.Settings> device) throws Exception {
        return call(name, arguments, device, "");
    }

    private ToolResult call(String name, String arguments, Optional<TurnDevice.Settings> device, String said)
            throws Exception {
        ToolContext context = ToolContext.root(AgentPrincipal.of(me, AgentChannel.APP), conversation, "schedule")
                .forTurn(said, Optional.empty(), Optional.empty())
                .withDevice(device.map(settings -> new TurnDevice(Optional.of(settings))));
        ToolGate gate = new ToolGate(
                List.of(new GetSettingsTool(desk), propose), refs, (principal, kind, id) -> true, call -> {}, json);
        return gate.call(SCHEDULE, context, new ToolCall("c1", name, json.readTree(arguments)));
    }

    private ToolResult propose(String arguments) throws Exception {
        return call("propose_settings", arguments, Optional.of(PHONE));
    }

    private List<PendingAction> cards() {
        return actions.get().pending(me);
    }

    private JsonNode onlyCard() {
        assertThat(cards()).hasSize(1);
        return cards().getFirst().payload();
    }

    @Test
    void readsAccountValuesTheDeviceAndTheChoicesButNotMarketing() throws Exception {
        JsonNode read =
                json.readTree(call("get_settings", "{}", Optional.of(PHONE)).content());

        assertThat(read.at("/account/notifications/team").asBoolean()).isTrue();
        assertThat(read.at("/account/notifications").has("marketing")).isFalse();
        assertThat(read.at("/account/automation_default").asText()).isEqualTo("MANUAL");
        assertThat(read.at("/account").has("automation")).isFalse();
        assertThat(read.at("/account/timezone").asText()).isEqualTo("Asia/Seoul");
        assertThat(read.at("/account/name").asText()).isEqualTo("재이");
        assertThat(read.at("/device/text_step").asInt()).isEqualTo(3);
        assertThat(read.at("/choices/themes/standard").asText()).isEqualTo("기본");
        assertThat(read.at("/choices/themes/latte").asText()).isEqualTo("라테");
        assertThat(read.at("/choices/themes").has("midnight")).isFalse();
        assertThat(read.at("/choices").has("sources")).isFalse();
    }

    @Test
    void withoutADeviceContextTheDeviceIsUnknown() throws Exception {
        JsonNode read =
                json.readTree(call("get_settings", "{}", Optional.empty()).content());

        assertThat(read.at("/device").asText()).isEqualTo("UNKNOWN");
    }

    @Test
    void valuesTheSettingsScreenCannotPickAreRejected() throws Exception {
        assertThat(propose("{\"theme\":\"neon\"}").outcome()).isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(propose("{\"text_step\":7}").outcome()).isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(propose("{\"week_start\":\"TUESDAY\"}").outcome()).isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(propose("{\"colored_weekends\":[\"FRIDAY\"]}").outcome()).isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(propose("{\"timezone\":\"Mars/Olympus\"}").outcome()).isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(propose("{\"timezone\":\"+09:00\"}").outcome()).isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(propose("{\"automation_default\":\"SOMETIMES\"}").outcome())
                .isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(propose("{\"automation_sources\":[\"share=MANUAL\"]}").outcome())
                .isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(propose("{\"name\":\"" + "가".repeat(51) + "\"}").outcome()).isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(propose("{}").outcome()).isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(cards()).isEmpty();
    }

    /** Plus 테마는 앱 외관 목록에 없다 — Omni도 고르지 못하고, 고를 수 있는 목록에도 보이지 않는다. */
    @Test
    void plusThemesCannotBePicked() throws Exception {
        assertThat(propose("{\"theme\":\"midnight\"}").outcome()).isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(cards()).isEmpty();
        assertThat(desk.themes()).extracting(SettingsDesk.Theme::id).containsExactly("standard", "latte");
    }

    /** 마케팅 수신은 바꿀 때마다 법적 동의 기록이 남는다 — 칸이 없어 관문이 모르는 칸으로 거절한다. */
    @Test
    void marketingCannotBeChanged() throws Exception {
        assertThat(propose.spec().params()).extracting(ToolParam::name).noneMatch(name -> name.contains("marketing"));

        ToolResult result = propose("{\"marketing\":true}");

        assertThat(result.outcome()).isEqualTo(ToolCallOutcome.INVALID_INPUT);
        assertThat(cards()).isEmpty();
    }

    @Test
    void aNameWithABannedWordGetsNoCard() throws Exception {
        assertThat(propose("{\"name\":\"바보\"}").content()).contains(SettingsDesk.NOT_ALLOWED);
        assertThat(cards()).isEmpty();
    }

    @Test
    void valuesThatAreAlreadySetGetNoCard() throws Exception {
        ToolResult result =
                propose("{\"team\":true,\"automation_default\":\"MANUAL\",\"timezone\":\"Asia/Seoul\",\"text_step\":3,"
                        + "\"colored_weekends\":[\"SUNDAY\",\"SATURDAY\"]}");

        assertThat(result.content()).contains(SettingsDesk.ALREADY_SET);
        assertThat(cards()).isEmpty();
    }

    @Test
    void phoneSettingsNeedTheDeviceContextOfThisMessage() throws Exception {
        ToolResult result = call("propose_settings", "{\"team\":false,\"theme\":\"latte\"}", Optional.empty());

        assertThat(result.content()).contains(SettingsDesk.NO_DEVICE_CONTEXT);
        assertThat(cards()).isEmpty();
    }

    @Test
    void oneCardCarriesOnlyTheChangingFieldsOfBothParts() throws Exception {
        propose("{\"team\":false,\"push\":true,\"theme\":\"latte\",\"text_step\":4,\"holidays_visible\":true,"
                + "\"automation_default\":\"AUTOMATIC\"}");

        JsonNode payload = onlyCard();
        assertThat(payload.at("/account/notifications").toString()).isEqualTo("{\"teamEnabled\":false}");
        assertThat(payload.at("/account/automation").toString()).isEqualTo("{\"defaultMode\":\"AUTOMATIC\"}");
        assertThat(payload.at("/device").toString()).isEqualTo("{\"themeId\":\"latte\",\"textStep\":4}");
        assertThat(payload.at("/shown/device")).isEqualTo(payload.at("/device"));
        assertThat(payload.at("/shown/account")).isEqualTo(payload.at("/account"));
        assertThat(payload.at("/shown/rows").findValuesAsText("section"))
                .containsExactly("알림", "Omni 일정 변환", "화면", "화면");
        assertThat(payload.at("/shown/rows/0").toString())
                .isEqualTo("{\"section\":\"알림\",\"key\":\"notifications.teamEnabled\",\"field\":\"모임\","
                        + "\"before\":\"켜짐\",\"after\":\"꺼짐\"}");
        assertThat(payload.at("/shown/rows/2/after").asText()).isEqualTo("라테");
    }

    /** 폰 시간대를 따라가는 채로 시간대만 바꾸면 앱이 다음에 폰 시간대로 되돌린다 — 따라가기도 함께 끈다. */
    @Test
    void changingTheTimezoneWhileFollowingThePhoneStopsFollowing() throws Exception {
        propose("{\"timezone\":\"America/New_York\"}");

        JsonNode payload = onlyCard();
        assertThat(payload.at("/account/timezone").asText()).isEqualTo("America/New_York");
        assertThat(payload.at("/device/timezoneFollowsDevice").asBoolean(true)).isFalse();
        assertThat(payload.at("/shown/rows").findValuesAsText("section")).containsExactly("시간대", "시간대");
    }

    @Test
    void aTimezoneAndFollowingThePhoneDoNotGoTogether() throws Exception {
        assertThat(propose("{\"timezone\":\"America/New_York\",\"timezone_follows_device\":true}")
                        .outcome())
                .isEqualTo(ToolCallOutcome.INVALID_INPUT);
    }

    @Test
    void aTimezoneWithoutADeviceContextChangesOnlyTheAccount() throws Exception {
        call("propose_settings", "{\"timezone\":\"America/New_York\"}", Optional.empty());

        assertThat(onlyCard().at("/device").isEmpty()).isTrue();
    }

    @Test
    void turningABranchOnWhilePushIsOffGetsNoCard() throws Exception {
        updateNotifications.update(me, NotificationSettingsUpdate.pushOnly(false));
        updateNotifications.update(me, new NotificationSettingsUpdate(null, null, null, null, null, null, null, false));

        assertThat(propose("{\"team\":true}").content()).contains(SettingsDesk.PUSH_OFF);
        assertThat(cards()).isEmpty();

        propose("{\"push\":true,\"team\":true}");
        assertThat(onlyCard().at("/account/notifications/pushEnabled").asBoolean())
                .isTrue();
    }

    /** "모임 알림 켜 줘"에 말하지 않은 푸시까지 실으면 막는다(실측 10-31). 푸시를 말했거나 갈래를 말하지 않은 답("응, 켜 줘")은 그대로다. */
    @Test
    void pushTheUserDidNotAskForIsNotTurnedOnWithABranch() throws Exception {
        updateNotifications.update(me, NotificationSettingsUpdate.pushOnly(false));
        updateNotifications.update(me, new NotificationSettingsUpdate(null, null, null, null, null, null, null, false));

        assertThat(call("propose_settings", "{\"push\":true,\"team\":true}", Optional.of(PHONE), "모임 알림 켜 줘")
                        .content())
                .contains(SettingsDesk.PUSH_OFF);
        assertThat(cards()).isEmpty();

        call("propose_settings", "{\"push\":true,\"team\":true}", Optional.of(PHONE), "모임 알림이랑 푸시도 켜 줘");
        assertThat(onlyCard().at("/account/notifications/pushEnabled").asBoolean())
                .isTrue();
    }

    @Test
    void aYesToTurningPushOnWithTheBranchMakesTheCard() throws Exception {
        updateNotifications.update(me, NotificationSettingsUpdate.pushOnly(false));
        updateNotifications.update(me, new NotificationSettingsUpdate(null, null, null, null, null, null, null, false));

        call("propose_settings", "{\"push\":true,\"team\":true}", Optional.of(PHONE), "응 같이 켜 줘");

        assertThat(onlyCard().at("/account/notifications/pushEnabled").asBoolean())
                .isTrue();
    }

    /** 푸시 전체를 다시 켜면 갈래가 모두 켜진다(설정 화면과 같은 규칙) — 카드가 그 결과를 보인다. */
    @Test
    void reopeningPushShowsTheBranchesItTurnsBackOn() throws Exception {
        updateNotifications.update(me, new NotificationSettingsUpdate(null, null, null, null, null, null, null, false));
        updateNotifications.update(me, NotificationSettingsUpdate.pushOnly(false));

        propose("{\"push\":true}");

        assertThat(onlyCard().at("/shown/rows").findValuesAsText("key"))
                .containsExactly("notifications.pushEnabled", "notifications.teamEnabled");
    }

    @Test
    void confirmingAppliesTheAccountPartThroughTheSettingsUseCases() throws Exception {
        propose("{\"team\":false,\"automation_default\":\"AUTOMATIC\","
                + "\"name\":\"재이짱\",\"timezone\":\"America/New_York\",\"theme\":\"latte\"}");
        PendingAction card = cards().getFirst();

        PendingAction done = actions.get().confirm(me, card.id(), json.createObjectNode());

        assertThat(done.status()).isEqualTo(PendingAction.Status.DONE);
        assertThat(done.result().orElseThrow().path("accountChanged").asBoolean())
                .isTrue();
        NotificationSettings after = notifications.findByUserId(me).orElseThrow();
        assertThat(after.teamEnabled()).isFalse();
        assertThat(after.pushEnabled()).isTrue();
        assertThat(automation.findByUserId(me).orElseThrow().defaultMode()).isEqualTo(AutomationMode.AUTOMATIC);
        assertThat(automation.findByUserId(me).orElseThrow().sourceOverrides()).isEmpty();
        User user = users.findById(me).orElseThrow();
        assertThat(user.nickname().value()).isEqualTo("재이짱");
        assertThat(user.timezone()).isEqualTo(ZoneId.of("America/New_York"));
    }

    /** 누를 때 그때의 값으로 다시 본다 — 그사이 남이 그 이름을 가져갔으면 아무것도 바꾸지 않고 카드는 다시 기다린다. */
    @Test
    void confirmingChecksAgainAndChangesNothingWhenTheNameWasTakenMeanwhile() throws Exception {
        propose("{\"name\":\"하늘\",\"timezone\":\"America/New_York\"}");
        PendingAction card = cards().getFirst();
        users.save(new User(UUID.randomUUID(), Nickname.of("하늘"), ZoneId.of("Asia/Seoul")));

        assertThatThrownBy(() -> actions.get().confirm(me, card.id(), json.createObjectNode()))
                .isInstanceOf(NicknameAlreadyTakenException.class);

        assertThat(users.findById(me).orElseThrow().timezone()).isEqualTo(ZoneId.of("Asia/Seoul"));
        assertThat(cards()).extracting(PendingAction::status).containsExactly(PendingAction.Status.PENDING);
    }

    /** 그사이 화면에서 같은 값이 됐으면 바꿀 것이 없다 — 카드는 끝나고 앱은 "이미 그렇게 되어 있어요"를 보인다. */
    @Test
    void confirmingAValueSetMeanwhileReportsNothingChanged() throws Exception {
        propose("{\"team\":false}");
        PendingAction card = cards().getFirst();
        updateNotifications.update(me, new NotificationSettingsUpdate(null, null, null, null, null, null, null, false));

        PendingAction done = actions.get().confirm(me, card.id(), json.createObjectNode());

        assertThat(done.status()).isEqualTo(PendingAction.Status.DONE);
        assertThat(done.result().orElseThrow().path("accountChanged").asBoolean())
                .isFalse();
    }

    /** 기기 몫만 바꾸는 카드는 앱이 바꾸고 누른다 — 서버는 끝냄으로 남긴다. */
    @Test
    void confirmingAPhoneOnlyCardJustFinishesIt() throws Exception {
        propose("{\"week_start\":\"SUNDAY\"}");

        PendingAction done = actions.get().confirm(me, cards().getFirst().id(), json.createObjectNode());

        assertThat(done.status()).isEqualTo(PendingAction.Status.DONE);
        assertThat(done.payload().at("/shown/device/weekStart").asText()).isEqualTo("SUNDAY");
    }

    /** 앱 외관 화면은 월·일·토요일 시작을 고른다 — 토요일도 고를 수 있다. */
    @Test
    void theWeekCanStartOnSaturday() throws Exception {
        propose("{\"week_start\":\"SATURDAY\"}");

        assertThat(onlyCard().at("/device/weekStart").asText()).isEqualTo("SATURDAY");
    }

    /** 같은 칸의 새 카드는 앞 카드를 닫고("다크로" → "아니 라테로"), 다른 칸의 카드는 따로 기다린다. */
    @Test
    void aNewCardForTheSameFieldsReplacesTheOldOne() throws Exception {
        propose("{\"text_step\":5}");
        propose("{\"text_step\":4}");
        propose("{\"team\":false}");

        assertThat(cards()).hasSize(2);
        assertThat(cards())
                .extracting(card -> card.payload().at("/device/textStep").asInt(-1))
                .containsExactlyInAnyOrder(4, -1);
    }
}
