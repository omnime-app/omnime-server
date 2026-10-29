package com.jaeychoi.omnime.domain.assistant.tool;

import java.time.DayOfWeek;
import java.util.Optional;
import java.util.Set;

/**
 * 이번 턴의 기기 문맥 — 사람이 이번 말과 함께 앱에서 실어 보낸 그 기기의 지금 상태. 서버는 기기 설정을 모르므로 이것이 유일한 출처다.
 * 받을 때 이미 검사를 지났다(앱이 고를 수 있는 값만). 몫마다 비어 있을 수 있다 — 다음에 보고 있는 화면 몫이 더해진다.
 *
 * @param settings 기기에만 있는 화면 설정. 앱이 싣지 않았으면 비어 있다
 */
public record TurnDevice(Optional<Settings> settings) {

    public TurnDevice {
        settings = settings == null ? Optional.empty() : settings;
    }

    /**
     * 기기의 화면 설정 — 앱 설정 화면의 값 그대로.
     *
     * @param themeId 고른 테마. 기본 테마는 {@code standard}
     * @param textStep 글자 크기 단계(0~6)
     * @param weekStart 주 시작 요일(월·일)
     * @param coloredWeekends 색을 칠하는 주말 요일(토·일 중)
     */
    public record Settings(
            String themeId,
            int textStep,
            DayOfWeek weekStart,
            Set<DayOfWeek> coloredWeekends,
            boolean holidaysVisible,
            boolean timezoneFollowsDevice) {

        public Settings {
            coloredWeekends = coloredWeekends == null ? Set.of() : Set.copyOf(coloredWeekends);
        }
    }
}
