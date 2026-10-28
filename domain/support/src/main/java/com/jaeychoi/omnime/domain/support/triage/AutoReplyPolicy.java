package com.jaeychoi.omnime.domain.support.triage;

import java.util.Set;

import com.jaeychoi.omnime.domain.support.CaseTopic;

import lombok.RequiredArgsConstructor;

/**
 * 자동 답을 허락하는가. <b>모델이 무엇을 골랐든 여기서 거절하면 사람에게 간다.</b> 사용자가 고른 종류(결제·계정)가 먼저이고, 모델의
 * 분류는 쓰는 법·내 상태일 때만 통한다.
 */
@RequiredArgsConstructor
public class AutoReplyPolicy {

    private static final Set<CaseTopic> NEVER =
            Set.of(CaseTopic.PAYMENT, CaseTopic.ACCOUNT, CaseTopic.PRIVACY, CaseTopic.OTHERS_DATA);
    private static final Set<CaseTopic> ALLOWED = Set.of(CaseTopic.HOW_TO, CaseTopic.MY_STATUS);

    private final TriageSettings settings;

    /**
     * @param userPicked 접수 때 사용자가 고른 종류로 정해 둔 분류
     */
    public boolean allows(CaseTopic userPicked, InquiryTriage triage, int autoRepliesToday) {
        if (!settings.autoReplyEnabled()) {
            return false;
        }
        if (NEVER.contains(userPicked) || NEVER.contains(triage.topic())) {
            return false;
        }
        if (!ALLOWED.contains(triage.topic())) {
            return false;
        }
        if (triage.confidence() < settings.minConfidence()) {
            return false;
        }
        return autoRepliesToday < settings.autoRepliesPerUserPerDay();
    }
}
