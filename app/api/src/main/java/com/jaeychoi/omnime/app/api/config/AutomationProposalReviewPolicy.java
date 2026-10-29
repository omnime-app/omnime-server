package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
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
 *
 * <p>확인이 필요한지에 더해 <b>왜</b> 필요한지까지 돌려준다. 신뢰도 미달과 모드에 의한 확인은 사용자에게
 * 같은 화면을 띄우더라도 서로 다른 사실이고, 임계값을 실사용 위에서 다시 그으려면 어느 쪽이 몇 건을
 * 붙잡고 있었는지가 남아 있어야 한다. 신뢰도를 먼저 보는 순서도 그래서다 — {@link AutomationPolicy}는
 * 둘 중 하나라도 걸리면 참을 돌려주므로, 이유를 가리려면 더 강한 쪽을 먼저 묻는다.
 */
@RequiredArgsConstructor
final class AutomationProposalReviewPolicy implements ProposalReviewPolicy {

    private final GetAutomationSettings getAutomationSettings;

    /**
     * 연동에서 온 입력은 <b>언제나 확인</b>이다 — 연동은 모임에 붙고, 모임 연동에서 찾은 일정은 모임의 "AI가 찾은 일정"으로 올라와
     * 멤버가 확인해 만든다(2026-10-05 사용자 결정). 연동이 없는 입력(공유·사진·말)은 내 기본 반영 방식과 출처별 재정의를 그대로 쓴다.
     *
     * <p><b>메신저에서 온 취소는 언제나 묻는다</b>(2026-10-29). 취소가 자동 모드에서 하한을 넘으면 바로 반영되게 되었지만, 그것은 사람이
     * 앱에서 시킨 지우기다 — 사람이 없는 단톡의 "회의 취소"가 내 달력의 일정을 지우면 지웠다는 것을 알아챌 사람이 없다. 연동 줄이
     * 없는(옛 길의) 제공자 출처도 같다.
     */
    @Override
    public ProposalReview review(
            UUID userId, InterpretationSource source, ProposalType type, double confidence, UUID connectionId) {
        AutomationSettings settings = getAutomationSettings.settingsFor(userId);
        ScheduleActionType actionType = actionTypeOf(type);
        if (!settings.meetsMinimumConfidence(actionType, confidence)) {
            return ProposalReview.requiring(ProposalReviewReason.BELOW_CONFIDENCE);
        }
        boolean fromMessenger = !source.inApp() && !source.isShare();
        boolean requiresConfirmation = connectionId != null
                || (actionType == ScheduleActionType.CANCEL && fromMessenger)
                || AutomationPolicy.requiresConfirmation(
                        settings, actionType, confidence, InputSourceKey.of(source.value()));
        return requiresConfirmation
                ? ProposalReview.requiring(ProposalReviewReason.AUTOMATION_MODE)
                : ProposalReview.automatic();
    }

    /**
     * 두 도메인이 같은 모양의 조치를 각자 들고 있어 여기서 옮긴다. {@code valueOf}로 이름을 믿지 않고
     * 값을 하나씩 적는 이유는, 한쪽에 값이 늘었을 때 런타임이 아니라 <b>컴파일</b>에서 걸리게 하기
     * 위해서다.
     */
    private static ScheduleActionType actionTypeOf(ProposalType type) {
        return switch (type) {
            case CREATE -> ScheduleActionType.CREATE;
            case UPDATE -> ScheduleActionType.UPDATE;
            case CANCEL -> ScheduleActionType.CANCEL;
                // 자동화 설정은 생성·변경·취소 셋으로만 갈린다. 하위 작업을 고치는 것은 있는 일정을 고치는
                // 것이라 변경의 규칙(자동 모드 + 확신 0.9 이상)을 따른다 — 고를 것을 하나 더 늘리지 않는다.
                // 코스 고치기도 있는 일정을 고치는 것이라 변경의 확신 문턱을 쓴다. 자동 모드여도 반영하지 않는 것은 해석이 정한다.
            case ADD_STEPS, EDIT_STEPS, EDIT_COURSE -> ScheduleActionType.UPDATE;
                // 참여 답은 이 정책을 거치지 않고 늘 확인 받는다(해석이 정한다). 남에게 알림이 가는 일이라 변경의 엄격한 쪽을 둔다.
            case ANSWER_INVITE -> ScheduleActionType.UPDATE;
        };
    }
}
