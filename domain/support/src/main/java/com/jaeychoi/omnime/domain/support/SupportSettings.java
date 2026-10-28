package com.jaeychoi.omnime.domain.support;

/**
 * 문의·신고 운영의 스위치와 상한. 설정에서 온다 — 지시문에 두지 않는다.
 *
 * @param enabled 끄면 접수는 그대로 되고 건만 만들지 않는다. 운영 채널·에이전트가 다 붙기 전까지 꺼 둔다
 * @param inquiryDailyLimit 한 사람이 하루에 에이전트에게 맡길 수 있는 문의 수. 넘는 문의도 건은 만들되 에이전트를 부르지 않고 바로
 *     사람에게 간다
 * @param triageEnabled 분류 에이전트를 부르는가. 끄면 모든 건이 정해진 말만 단 채 바로 사람에게 간다
 * @param investigationEnabled 조사 에이전트가 있는가. 없으면 [조사] 버튼을 달지 않는다 — 눌러도 집어 갈 쪽이 없다
 */
public record SupportSettings(
        boolean enabled, int inquiryDailyLimit, boolean triageEnabled, boolean investigationEnabled) {
    public SupportSettings {
        if (inquiryDailyLimit < 1) {
            throw new IllegalArgumentException("the daily inquiry limit must be positive");
        }
    }
}
