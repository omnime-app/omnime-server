package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.InterpretationInputKind;
import com.jaeychoi.omnime.domain.interpretation.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.user.AutomationPolicy;
import com.jaeychoi.omnime.domain.user.AutomationSettings;
import com.jaeychoi.omnime.domain.user.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.InputSourceKind;
import com.jaeychoi.omnime.domain.user.ScheduleActionType;

import lombok.RequiredArgsConstructor;

/**
 * 자동화 설정으로 제안의 확인 필요 여부를 판정한다. 판정 자체는 {@link AutomationPolicy}가 하고 이
 * 클래스는 {@code domain:interpretation}과 {@code domain:user}를 엮기만 한다 — 두 모듈을 함께 아는
 * 곳은 {@code app:api}뿐이다.
 */
@RequiredArgsConstructor
final class AutomationProposalReviewPolicy implements ProposalReviewPolicy {

    private final GetAutomationSettings getAutomationSettings;

    @Override
    public ProposalReview review(UUID userId, InterpretationInputKind inputKind, double confidence) {
        AutomationSettings settings = getAutomationSettings.settingsFor(userId);
        return new ProposalReview(
                confidence < settings.minimumConfidence(),
                AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CREATE, confidence, sourceKindOf(inputKind)));
    }

    private static InputSourceKind sourceKindOf(InterpretationInputKind inputKind) {
        return switch (inputKind) {
            case TEXT -> InputSourceKind.TEXT;
            case IMAGE -> InputSourceKind.IMAGE;
        };
    }
}
