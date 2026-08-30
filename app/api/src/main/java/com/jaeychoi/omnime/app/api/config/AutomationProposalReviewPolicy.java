package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.user.automation.AutomationPolicy;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.InputSourceKey;
import com.jaeychoi.omnime.domain.user.automation.ScheduleActionType;

import lombok.RequiredArgsConstructor;

/**
 * 자동화 설정으로 제안의 확인 필요 여부를 판정한다. 판정 자체는 {@link AutomationPolicy}가 하고 이
 * 클래스는 {@code domain:interpretation}과 {@code domain:user}를 엮기만 한다 — 두 모듈을 함께 아는
 * 곳은 {@code app:api}뿐이다.
 *
 * <p>두 모듈이 각자 같은 모양의 출처 키를 들고 있어 옮기는 일은 값 하나를 넘기는 것으로 끝난다. 양쪽
 * 모두 소문자·공백 없는 값으로 정규화하므로 직접 입력의 {@code "text"}는 그대로
 * {@code InputSourceKey.direct(TEXT)}와 같은 키가 된다.
 */
@RequiredArgsConstructor
final class AutomationProposalReviewPolicy implements ProposalReviewPolicy {

    private final GetAutomationSettings getAutomationSettings;

    @Override
    public ProposalReview review(UUID userId, InterpretationSource source, double confidence) {
        AutomationSettings settings = getAutomationSettings.settingsFor(userId);
        return new ProposalReview(
                confidence < settings.minimumConfidence(),
                AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CREATE, confidence, InputSourceKey.of(source.value())));
    }
}
