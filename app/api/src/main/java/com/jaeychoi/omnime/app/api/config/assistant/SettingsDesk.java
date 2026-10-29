package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.DayOfWeek;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.theme.ListColorThemes;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.UserProfile;
import com.jaeychoi.omnime.domain.user.automation.AppOriginKind;
import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.DirectInputKind;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.InputSourceKey;
import com.jaeychoi.omnime.domain.user.notification.GetNotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettings;

import lombok.RequiredArgsConstructor;

/**
 * Omni가 설정을 읽고 바꾸는 카드를 낼 때 함께 쓰는 것 — 지금 값, 고를 수 있는 값, 카드에 보일 이름(2026-10-29 기획 "Omni로 설정
 * 바꾸기"). <b>고를 수 있는 값은 앱 설정 화면과 같다</b> — 목록 밖의 값은 도구가 받지 않는다.
 *
 * <ul>
 *   <li>계정 몫(서버에 있는 것): 알림 여섯 갈래(마케팅 수신은 빠진다 — 바꿀 때마다 동의 기록이 남는 법적 의사 표시라서), Omni 일정
 *       변환(기본 반영 방식·출처별), 시간대, 이름
 *   <li>기기 몫(앱에만 있는 것): 테마·글자 크기·주 시작·주말 색·공휴일 표시·시간대 따라가기. 지금 값은 이번 말의 기기 문맥에서만 안다
 * </ul>
 *
 * <p>출처별 반영 방식은 앱 안의 문 넷(직접 쓴 글·사진·공유하기·말로 넣기)만이다. 메신저 연동은 모임에 붙어 연동마다 제 방식을
 * 들고(2026-10-05) 이 설정을 따르지 않는다.
 */
@RequiredArgsConstructor
public final class SettingsDesk {
    /** 기기 설정을 바꾸려 했는데 이번 말에 기기 문맥이 없다(옛 앱·공유하기). */
    static final String NO_DEVICE_CONTEXT = "NO_DEVICE_CONTEXT";
    /** 말한 값이 모두 지금 값과 같다. */
    static final String ALREADY_SET = "ALREADY_SET";
    /** 이름에 금칙어가 있다(앱의 이름 바꾸기와 같은 검사). */
    static final String NOT_ALLOWED = "NOT_ALLOWED";

    /** 앱의 기본 테마 — 시스템 색으로 폰의 밝게/어둡게를 따른다. 테마 목록에는 없고 앱이 늘 맨 앞에 둔다. */
    static final String STANDARD_THEME = "standard";

    static final String SECTION_NOTIFICATIONS = "알림";
    static final String SECTION_AUTOMATION = "Omni 일정 변환";
    static final String SECTION_TIMEZONE = "시간대";
    static final String SECTION_PROFILE = "프로필";
    static final String SECTION_DISPLAY = "화면";

    /** 알림 갈래 — 도구 칸 이름 → (설정 칸, 화면 이름). 차례는 설정 화면의 차례다. */
    static final List<Branch> BRANCHES = List.of(
            new Branch("push", "pushEnabled", "푸시 알림", NotificationSettings::pushEnabled),
            new Branch(
                    "requested_analysis",
                    "requestedAnalysisEnabled",
                    "요청한 분석",
                    NotificationSettings::requestedAnalysisEnabled),
            new Branch("event_reminder", "eventReminderEnabled", "일정 알림", NotificationSettings::eventReminderEnabled),
            new Branch("held_request", "heldRequestEnabled", "보관함", NotificationSettings::heldRequestEnabled),
            new Branch(
                    "shared_challenge",
                    "sharedChallengeEnabled",
                    "함께하는 챌린지",
                    NotificationSettings::sharedChallengeEnabled),
            new Branch("team", "teamEnabled", "모임", NotificationSettings::teamEnabled));

    /** 출처별 반영 방식을 고를 수 있는 문(출처 키 → 화면 이름). */
    static final Map<String, String> SOURCES = sources();

    private final GetNotificationSettings notifications;
    private final GetAutomationSettings automation;
    private final GetUserProfile profiles;
    private final ListColorThemes themes;

    /** 알림 갈래 하나. */
    record Branch(String param, String field, String label, Function<NotificationSettings, Boolean> value) {}

    /** 고를 수 있는 테마 하나. */
    record Theme(String id, String name) {}

    /** 이 사람의 지금 계정 설정. */
    record Account(
            NotificationSettings notifications, AutomationSettings automation, ZoneId timezone, String nickname) {

        /** 출처에 따로 정한 방식. 없으면 기본을 따른다. */
        Optional<AutomationMode> overrideOf(String source) {
            return Optional.ofNullable(automation.sourceOverrides().get(InputSourceKey.of(source)));
        }
    }

    Account accountOf(UUID userId) {
        UserProfile profile = profiles.byId(userId);
        return new Account(
                notifications.settingsFor(userId),
                automation.settingsFor(userId),
                profile.user().timezone(),
                profile.user().nickname().value());
    }

    /** 고를 수 있는 테마 — 기본이 맨 앞, 그다음 테마 목록(앱 외관 화면과 같다). */
    List<Theme> themes() {
        List<Theme> all = new ArrayList<>();
        all.add(new Theme(STANDARD_THEME, "기본"));
        themes.list().themes().forEach(theme -> all.add(new Theme(theme.id(), theme.name())));
        return List.copyOf(all);
    }

    Optional<Theme> themeOf(String id) {
        return themes().stream().filter(theme -> theme.id().equals(id)).findFirst();
    }

    /** 카드·결과에 보일 테마 이름. 목록에서 내려간 테마면 id 그대로다. */
    String themeName(String id) {
        return themeOf(id).map(Theme::name).orElse(id);
    }

    /** 시간대는 지역 이름만(Asia/Seoul) — 앱 화면이 도시 목록에서 고르고, "+09:00" 같은 고정 시차는 고를 수 없다. */
    static boolean isRegionZone(String zone) {
        return ZoneId.getAvailableZoneIds().contains(zone);
    }

    static String onOff(boolean on) {
        return on ? "켜짐" : "꺼짐";
    }

    static String modeName(AutomationMode mode) {
        return mode == AutomationMode.AUTOMATIC ? "자동" : "확인";
    }

    static String overrideName(Optional<AutomationMode> mode) {
        return mode.map(SettingsDesk::modeName).orElse("기본 따름");
    }

    static String weekdayName(DayOfWeek day) {
        return switch (day) {
            case MONDAY -> "월요일";
            case TUESDAY -> "화요일";
            case WEDNESDAY -> "수요일";
            case THURSDAY -> "목요일";
            case FRIDAY -> "금요일";
            case SATURDAY -> "토요일";
            case SUNDAY -> "일요일";
        };
    }

    /** 주말 색 — "토·일", "토", "일", "없음". */
    static String weekendsName(Set<DayOfWeek> days) {
        if (days.isEmpty()) {
            return "없음";
        }
        return days.stream()
                .sorted()
                .map(day -> day == DayOfWeek.SATURDAY ? "토" : "일")
                .collect(Collectors.joining("·"));
    }

    private static Map<String, String> sources() {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put(InputSourceKey.direct(DirectInputKind.TEXT).value(), "직접 쓴 글");
        sources.put(InputSourceKey.direct(DirectInputKind.IMAGE).value(), "사진");
        sources.put(InputSourceKey.appOrigin(AppOriginKind.SHARE).value(), "공유하기");
        sources.put(InputSourceKey.appOrigin(AppOriginKind.VOICE).value(), "말로 넣기");
        return Collections.unmodifiableMap(sources);
    }
}
