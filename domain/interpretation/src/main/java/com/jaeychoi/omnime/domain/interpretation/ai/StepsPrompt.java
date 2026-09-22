package com.jaeychoi.omnime.domain.interpretation.ai;

/**
 * 적어 둔 글을 <b>하위 작업으로 나눠 달라</b>고 하는 지시문.
 *
 * <p>일정을 읽는 지시문({@link SchedulePrompt})과 <b>따로인 이유</b>는 묻는 것이 다르기 때문이다.
 * 저쪽은 "이 글에 일정이 있나"를 묻고 여기는 "이 일을 어떻게 나누나"를 묻는다. 한 지시문에 둘을
 * 담으면 부를 때마다 쓰지 않는 절반이 실려 가고, 무엇보다 <b>모델이 갈림길을 하나 더 만난다.</b>
 *
 * <p><b>날짜가 없다.</b> 하위 작업에는 날이 없고 — 날이 생기면 그것은 그냥 일정 여러 개다 — 그래서
 * 기준 시각도, 날짜 표도, 시간대도 필요 없다. 그만큼 이 지시문은 짧다.
 *
 * <p><b>짧게 유지한다.</b> 이 지시문은 캐시 문턱(1024) 아래라 부를 때마다 정가를 내는데, 그것이
 * 맞다 — 버튼을 눌러야 도는 길이라 자주 불리지 않고, 길게 써서 얻을 정확도보다 <b>지시가 적어서
 * 지켜지는 것</b>이 크다.
 */
record StepsPrompt(int maxSteps) {

    /**
     * 저장된 제안이 어느 지시문에서 나왔는지 남기는 이름. 규칙은 {@link SchedulePrompt#VERSION}과 같다 —
     * {@code <이름>-<본문을 마지막으로 고친 날짜>}. <b>아래 본문을 고치면 이 날짜도 함께 올린다.</b>
     */
    static final String VERSION = "schedule-steps-2026-09-22";

    String text() {
        return """
                Break the note into the steps needed to finish it. JSON only:
                {"steps":["...","..."]}

                Each step is one action, in the order it should be done, in the note's own language.
                Keep the words the note uses; do not invent detail it does not give.
                A step is short - a few words, never a sentence with a period.
                Steps have no dates. If the note names a date, that belongs to the event, not a step.
                Merge what is really one action. Split what is really two.
                At most %d steps. If the note holds more, keep the ones that must happen.
                Nothing to break up - one action, or no action at all -> {"steps":[]}.
                Never answer with anything but the JSON.
                """
                .formatted(maxSteps);
    }
}
