package com.jaeychoi.omnime.domain.interpretation.ai;

/**
 * 실측(LiveFiveProbe)이 운영 지시문의 이름을 그대로 읽게 하는 다리. 이름을 실측에 다시 적으면 지시문을 고친 뒤 어긋난다 —
 * 같은 패키지 이름에 두어 패키지 전용 값을 읽는다. 시험 소스에만 있다.
 */
public final class PromptVersionBridge {

    private PromptVersionBridge() {}

    public static String version() {
        return SchedulePrompt.VERSION;
    }
}
