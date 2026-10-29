package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * 기기 문맥 — 앱이 Omni에게 말할 때 함께 싣는 <b>그 기기의 지금 상태</b>(2026-10-29 기획 "Omni로 설정 바꾸기"). 서버는 기기 설정을
 * 모르므로 앱이 말마다 보낸다. 말과 함께 저장해 늦게 도는 턴·재시도도 보낸 때의 값을 읽는다.
 *
 * <p>지금은 화면 설정({@link Settings}) 한 몫이다. 다음 일("지금 화면 요약해 줘")이 보고 있는 화면 몫을 같은 묶음에 더한다 — 몫마다
 * 따로 비어 있을 수 있다. 앱이 보내지 않은 말(메신저·분석·옛 요청)에는 기기 문맥이 없다.
 *
 * @param settings 기기에만 있는 화면 설정. 앱이 싣지 않았으면 비어 있다
 */
public record DeviceContext(Optional<Settings> settings) {

    public DeviceContext {
        settings = settings == null ? Optional.empty() : settings;
    }

    public static DeviceContext of(Settings settings) {
        return new DeviceContext(Optional.ofNullable(settings));
    }

    /** 실은 몫이 하나도 없다 — 저장하지 않는다. */
    public boolean isEmpty() {
        return settings.isEmpty();
    }

    /**
     * 기기의 화면 설정 — 앱의 설정 화면에서 고르는 값 그대로다. 고를 수 없는 값은 받지 않는다(앱이 잘못 만든 요청이라 400).
     *
     * @param themeId 고른 테마의 이름. 앱의 기본 테마는 {@code standard}, 나머지는 테마 목록({@code /v1/themes})의 id
     * @param textStep 글자 크기 단계. {@value #MIN_TEXT_STEP}~{@value #MAX_TEXT_STEP}
     * @param weekStart 주 시작 요일. 월요일·일요일·토요일(앱 외관 화면이 고르는 셋)
     * @param coloredWeekends 색을 칠하는 주말 요일. 토·일 중에서 고르고 비어 있을 수 있다
     * @param holidaysVisible 공휴일을 달력에 보이는가
     * @param timezoneFollowsDevice 시간대가 폰의 시스템 설정을 따라가는가
     */
    public record Settings(
            String themeId,
            int textStep,
            DayOfWeek weekStart,
            Set<DayOfWeek> coloredWeekends,
            boolean holidaysVisible,
            boolean timezoneFollowsDevice) {

        public static final int MIN_TEXT_STEP = 0;
        public static final int MAX_TEXT_STEP = 6;
        /** 테마 이름의 길이 상한. 목록의 id는 짧은 영문이다 — 긴 글이 실려 와 저장되지 않게. */
        public static final int MAX_THEME_ID_LENGTH = 64;

        public static final Set<DayOfWeek> WEEK_STARTS =
                EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.SUNDAY, DayOfWeek.SATURDAY);
        public static final Set<DayOfWeek> WEEKEND_DAYS = EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);

        public Settings {
            if (themeId == null || themeId.isBlank()) {
                throw new InvalidDeviceContextException("A theme id is required");
            }
            themeId = themeId.strip();
            if (themeId.length() > MAX_THEME_ID_LENGTH) {
                throw new InvalidDeviceContextException(
                        "A theme id must be at most " + MAX_THEME_ID_LENGTH + " characters");
            }
            if (textStep < MIN_TEXT_STEP || textStep > MAX_TEXT_STEP) {
                throw new InvalidDeviceContextException(
                        "The text step must be between " + MIN_TEXT_STEP + " and " + MAX_TEXT_STEP);
            }
            if (weekStart == null || !WEEK_STARTS.contains(weekStart)) {
                throw new InvalidDeviceContextException("The week starts on MONDAY, SUNDAY or SATURDAY");
            }
            coloredWeekends = coloredWeekends == null || coloredWeekends.isEmpty()
                    ? Set.of()
                    : Set.copyOf(EnumSet.copyOf(coloredWeekends));
            if (!WEEKEND_DAYS.containsAll(coloredWeekends)) {
                throw new InvalidDeviceContextException("Only SATURDAY and SUNDAY can be colored as weekends");
            }
        }
    }
}
