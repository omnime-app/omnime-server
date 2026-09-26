package com.jaeychoi.omnime.domain.billing;

import java.time.Duration;
import java.util.List;

/**
 * 한 요금제가 허락하는 것.
 *
 * <p><b>서버가 막는 것과 앱이 막는 것이 함께 있다.</b> 해석 수·연동 수·방 수는 서버가 막고, 음성 한 번의
 * 길이는 앱이 막는다(녹음이 서버로 오지 않으므로 서버는 볼 수 없다). 앱이 막는 값도 여기 두는 이유는
 * 상한을 정하는 곳이 한 곳이어야 요금제를 바꿀 때 앱 배포 없이 따라오기 때문이다.
 *
 * @param monthlyInterpretations 한 구간에 사용자가 일으킬 수 있는 해석 수
 * @param maxIntegrations 붙일 수 있는 연동 수
 * @param maxRoomsPerIntegration 연동 하나가 고를 수 있는 대화방 수
 * @param voiceSeconds 음성 입력 한 번의 최대 길이(초)
 * @param voiceCharacters 음성 한 번에 받아쓰는 최대 글자 수
 * @param maxCategories 가질 수 있는 일정 종류 수(가입 때 심어 준 기본 넷도 이 수에 든다)
 * @param maxStepsPerSchedule 한 일정이 담을 수 있는 하위 작업 수
 * @param adFree 광고를 보이지 않는가
 * @param calendarImportInterval 붙여 둔 외부 캘린더(네이버 예약)를 다시 가져오기까지의 간격
 * @param integrationPollInterval 푸시가 없는 연동(네이버 밴드)의 고른 방을 다시 읽기까지의 간격
 * @param sharing 일정 공유의 상한. 늘 <b>공유하는 사람(소유자)</b>의 요금제로 잰다
 */
public record PlanLimits(
        int monthlyInterpretations,
        int maxIntegrations,
        int maxRoomsPerIntegration,
        int voiceSeconds,
        int voiceCharacters,
        int maxCategories,
        int maxStepsPerSchedule,
        boolean adFree,
        Duration calendarImportInterval,
        Duration integrationPollInterval,
        Sharing sharing) {

    /**
     * 일정 공유의 상한. <b>앱은 요금제를 모른다</b> — 이 숫자는 그 일정의 공유 화면 응답에만 실려 나간다.
     *
     * @param maxSharedSchedules 한 사람이 동시에 공유 중일 수 있는 일정 수(함께하는 사람이나 켜진 링크가 있는 일정)
     * @param maxMembersPerSchedule 일정 하나에 함께할 수 있는 사람 수(소유자 제외). 링크로 들어올 수 있는 자리도 이것이다
     * @param shareDurations 공유(QR·링크)를 만들 때 고를 수 있는 기간. 첫 값이 기본이다
     * @param maxActiveSharePerSchedule 일정 하나에 동시에 켜 둘 수 있는 공유(QR·링크) 수
     */
    public record Sharing(
            int maxSharedSchedules,
            int maxMembersPerSchedule,
            List<Duration> shareDurations,
            int maxActiveSharePerSchedule) {

        public Sharing {
            requirePositive(maxSharedSchedules, "maxSharedSchedules");
            requirePositive(maxMembersPerSchedule, "maxMembersPerSchedule");
            requirePositive(maxActiveSharePerSchedule, "maxActiveSharePerSchedule");
            if (shareDurations == null || shareDurations.isEmpty()) {
                throw new IllegalArgumentException("shareDurations must not be empty");
            }
            shareDurations.forEach(duration -> requirePositive(duration, "shareDurations"));
            shareDurations = List.copyOf(shareDurations);
        }
    }

    public PlanLimits {
        requirePositive(monthlyInterpretations, "monthlyInterpretations");
        requirePositive(maxIntegrations, "maxIntegrations");
        requirePositive(maxRoomsPerIntegration, "maxRoomsPerIntegration");
        requirePositive(voiceSeconds, "voiceSeconds");
        requirePositive(voiceCharacters, "voiceCharacters");
        requirePositive(maxCategories, "maxCategories");
        requirePositive(maxStepsPerSchedule, "maxStepsPerSchedule");
        requirePositive(calendarImportInterval, "calendarImportInterval");
        requirePositive(integrationPollInterval, "integrationPollInterval");
        if (sharing == null) {
            throw new IllegalArgumentException("sharing must not be null");
        }
    }

    /** 0이면 워커가 같은 계정을 쉬지 않고 두들긴다. 제공자 쪽에서 막히는 것은 그다음이다. */
    private static void requirePositive(Duration interval, String name) {
        if (interval == null || interval.isZero() || interval.isNegative()) {
            throw new IllegalArgumentException(name + " must be positive: " + interval);
        }
    }

    /** 0 이하는 설정 실수다. 0이면 아무것도 못 하는 요금제가 조용히 생긴다. */
    private static void requirePositive(int value, String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive: " + value);
        }
    }
}
