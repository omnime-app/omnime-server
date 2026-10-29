package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.DayOfWeek;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.theme.ColorTheme;
import com.jaeychoi.omnime.domain.theme.ListColorThemes;
import com.jaeychoi.omnime.domain.theme.ThemeTier;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.UserProfile;
import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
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

    /** 푸시 전체가 꺼진 채 갈래를 켜려 했다. 설정 화면도 그때 갈래를 잠근다 — 푸시부터 켜야 한다. */
    static final String PUSH_OFF = "PUSH_OFF";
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
                    "요청 처리 결과",
                    NotificationSettings::requestedAnalysisEnabled),
            new Branch("event_reminder", "eventReminderEnabled", "일정 알림", NotificationSettings::eventReminderEnabled),
            new Branch("held_request", "heldRequestEnabled", "보관함 요청", NotificationSettings::heldRequestEnabled),
            new Branch(
                    "shared_challenge",
                    "sharedChallengeEnabled",
                    "함께하는 챌린지",
                    NotificationSettings::sharedChallengeEnabled),
            new Branch("team", "teamEnabled", "모임", NotificationSettings::teamEnabled));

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
            NotificationSettings notifications, AutomationSettings automation, ZoneId timezone, String nickname) {}

    Account accountOf(UUID userId) {
        UserProfile profile = profiles.byId(userId);
        return new Account(
                notifications.settingsFor(userId),
                automation.settingsFor(userId),
                profile.user().timezone(),
                profile.user().nickname().value());
    }

    /**
     * 고를 수 있는 테마 — 기본이 맨 앞, 그다음 무료 테마(앱 외관 화면과 같다). Plus 테마는 앱 목록에 없으니 Omni도 고르지 못한다.
     */
    List<Theme> themes() {
        List<Theme> all = new ArrayList<>();
        all.add(new Theme(STANDARD_THEME, "기본"));
        allThemes().stream()
                .filter(theme -> theme.tier() == ThemeTier.FREE)
                .forEach(theme -> all.add(new Theme(theme.id(), theme.name())));
        return List.copyOf(all);
    }

    Optional<Theme> themeOf(String id) {
        return themes().stream().filter(theme -> theme.id().equals(id)).findFirst();
    }

    /** 카드·결과에 보일 테마 이름. 지금 쓰는 테마는 Plus여도 이름으로 보인다. 목록에서 내려간 테마면 id 그대로다. */
    String themeName(String id) {
        if (id.equals(STANDARD_THEME)) {
            return "기본";
        }
        return allThemes().stream()
                .filter(theme -> theme.id().equals(id))
                .findFirst()
                .map(ColorTheme::name)
                .orElse(id);
    }

    private List<ColorTheme> allThemes() {
        return themes.list().themes();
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
}
