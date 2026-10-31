package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.roster.ProposeRosterRequestTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.shift.ProposeShiftOvertimeTool;
import com.jaeychoi.omnime.app.api.config.assistant.roster.shift.ProposeShiftsTool;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.InputSourceKey;

import lombok.RequiredArgsConstructor;

/**
 * 확인 카드 대신 바로 해도 되는 일의 표와 그 가름(기획 2026-10-29 "Omni 자동 적용 범위" 3절). <b>표는 여기 한 곳이다</b> — 지시문은
 * 모델에게 확신을 내라고만 하고, 무엇을 바로 할지는 이 코드가 정한다.
 *
 * <p>바로 하는 조건은 다섯 다다.
 *
 * <ol>
 *   <li>카드 종류가 {@link #FLOORS}에 있다(개인 근무 넣기·연장은 2026-11-01, 근무 시간대 저장은 설정이라 늘 카드). 없는 종류(모임 관리·공유·초대·가입 답·조율 열기/마감/확정/다시 알림·모임 일정·나가기·
 *       설정·근무표의 칸·진행·근무 바꾸기)는 언제나 카드다 — 남에게 닿거나 되돌리기 어렵다. 메모 끝냄도 언제나 카드다 — 메모는 지우면 행이 없어져(지움 표시가 없다)
 *       되살릴 길이 없다(2026-10-29 사용자)
 *   <li>사람이 보고 있는 앱의 대화다({@link AgentChannel#APP}, 연동 없음). 메신저·분석·바깥 앱은 언제나 카드다
 *   <li>이 입력 출처의 반영 방식이 자동이다({@link AutomationSettings#modeFor}) — 일정 제안과 같은 설정이다
 *   <li>모델이 낸 확신이 {@code max(사용자 최소 신뢰도, 종류의 하한)} 이상이다. 확신을 내지 않았으면 카드다(모르면 묻는다)
 *   <li>이 턴의 모델이 다른 사람이 쓴 글을 읽지 않았다({@link ToolContext#tainted}). 읽었으면 그 글의 숨은 지시에 끌려간 일일 수 있어 카드다 —
 *       맡긴 에이전트가 읽었어도 같다(한 턴에 한 표시)
 * </ol>
 *
 * <p>일정 제안이 되는 도구(새 일정·바꾸기·코스·지우기·하위 작업)는 이 표를 지나지 않는다 — 제안 규칙이 같은 설정으로
 * {@code ScheduleActionType}의 하한(새 일정은 사용자 값, 바꾸기·코스·하위 작업 0.90, 지우기 0.95)으로 가른다.
 *
 * <p>바로 하기로 했어도 실행이 걸리면 기다리는 카드가 된다({@link PendingActions#apply}).
 */
@RequiredArgsConstructor
public final class AutoApply {

    /** 바로 해도 되는 카드 종류와 그 하한(0~1). 여기 없는 종류는 언제나 카드다. */
    static final Map<String, Double> FLOORS = Map.of(
            ProposeCompleteTool.KIND, 0.90,
            ProposeRestoreTool.KIND, 0.90,
            ProposePollAnswerTool.KIND, 0.90,
            ProposeCreateTeamTool.KIND, 0.90,
            ProposeRosterRequestTool.KIND, 0.90,
            // 개인 근무 넣기는 새 일정 제안과 같은 판정이다 — 종류의 하한 없이 사람의 최소 신뢰도(개인 근무 서버 설계 8-4).
            ProposeShiftsTool.KIND, 0.0,
            ProposeShiftOvertimeTool.KIND, 0.90);

    /**
     * 남의 글을 읽은 턴이라 바로 하지 않았다는 까닭. 카드 없는 쓰기(메모 쓰기·고치기·모임 일정 숨기기)는 같은 일을 하는 확인 카드가 되고 결과에 이 까닭이
     * 붙는다({@link #askedFirst}). 카드 닫기·제안 닫기는 하지 않고 이 까닭과 함께 사람이 그 카드의 버튼으로 닫으라고 알린다({@link
     * #refusedWhenTainted}). 모델은 카드에서 확인하거나 앱에서 하라고 말한다.
     */
    public static final String READ_OTHERS_TEXT = "READ_OTHERS_TEXT";

    /** 오염된 턴의 카드 닫기 결과에 붙는 다음 길 — 막다른 길이 아니라 사람이 그 카드의 버튼을 누르면 된다. */
    static final String CLOSE_IT_ON_THE_CARD = "the user can close it with the card's own button";

    /**
     * 카드 닫기·제안 닫기의 첫 줄 — 이 턴이 남의 글을 읽었으면({@link ToolContext#tainted}) 닫지 않고 {@code {key: READ_OTHERS_TEXT,
     * "user_can": …}}를 돌려준다. 그 글에 숨은 지시("카드 닫아")가 사람 몰래 사람이 기다리던 카드를 치우지 못하게 한다. 닫기 카드를 따로 두지 않는 까닭은
     * 기다리는 카드 자체에 이미 닫는 버튼이 있어서다 — 카드를 닫는 카드는 같은 누름을 한 번 더 시킬 뿐이다. 근무표 만들기 세션의 값 넣기는 여기에 들지
     * 않는다 — 마지막 확인 카드가 멤버와 기간을 다 보여 준다.
     *
     * @param key 그 도구가 못 했을 때 쓰는 덧말 열쇠({@code not_dismissed})
     */
    public static Optional<ToolOutput> refusedWhenTainted(ToolContext context, String key) {
        if (!context.tainted()) {
            return Optional.empty();
        }
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put(key, READ_OTHERS_TEXT);
        notes.put("user_can", CLOSE_IT_ON_THE_CARD);
        return Optional.of(new ToolOutput(List.of(), notes));
    }

    /**
     * 오염된 턴이라 카드 없는 쓰기 대신 낸 확인 카드에 까닭을 붙인다 — 모델이 "했어요"가 아니라 "카드에서 확인해 주세요"라고 말하게. 카드를 내지 못했으면
     * (빈 글·한도) 그대로 돌려준다.
     */
    public static ToolOutput askedFirst(ToolOutput card) {
        if (card.entities().isEmpty()) {
            return card;
        }
        Map<String, Object> notes = new LinkedHashMap<>(card.notes());
        notes.put("asked_first", READ_OTHERS_TEXT);
        return new ToolOutput(card.entities(), notes, card.othersText());
    }

    /** 바로 할 수 있는 도구가 받는 확신 칸. 내지 않으면 카드다. */
    public static final ToolParam CONFIDENCE = ToolParam.optionalInteger(
            "confidence",
            "0-100: how sure you are the user's words point at this target and ask for this change; leave out if unsure");

    private final GetAutomationSettings settings;

    /** 모델이 낸 확신(0~100)을 0~1로. 내지 않았으면 비어 있다. */
    public static Optional<Double> confidenceOf(ToolInput input) {
        Optional<Long> percent = input.integer("confidence");
        if (percent.isPresent() && (percent.get() < 0 || percent.get() > 100)) {
            throw ToolRejectedException.invalidInput("confidence must be 0-100");
        }
        return percent.map(value -> value / 100.0);
    }

    /** 이 카드를 기다리지 않고 바로 해도 되는가. */
    boolean allows(ToolContext context, String kind, Optional<Double> confidence) {
        Double floor = FLOORS.get(kind);
        if (floor == null || confidence.isEmpty() || context.tainted() || context.guessedTarget()) {
            return false;
        }
        if (context.principal().channel() != AgentChannel.APP
                || context.principal().connectionId().isPresent()) {
            return false;
        }
        AutomationSettings mine = settings.settingsFor(context.principal().userId());
        if (mine.modeFor(sourceKeyOf(context)) != AutomationMode.AUTOMATIC) {
            return false;
        }
        return confidence.get() >= Math.max(mine.minimumConfidence(), floor);
    }

    /**
     * 바로 해도 되면 바로 하고, 아니면 카드를 남긴다. 모델에게는 바로 했는지와 되돌릴 수 있는지만 알린다.
     *
     * @param summary 기다리는 카드의 한 줄
     * @param doneSummary 바로 한 카드의 한 줄(지난 일로)
     */
    public ToolOutput offer(
            PendingActions actions,
            ToolContext context,
            String kind,
            ObjectNode payload,
            String summary,
            String doneSummary,
            Optional<Double> confidence) {
        if (!allows(context, kind, confidence)) {
            return ActionCards.offer(actions, context, kind, payload, summary);
        }
        return ActionCards.outputOf(actions, context, actions.apply(context, kind, payload, summary, doneSummary));
    }

    /** 제안 규칙과 같은 출처 키 — 출처가 없는 턴은 앱에서 적은 글이다. */
    private static InputSourceKey sourceKeyOf(ToolContext context) {
        return InputSourceKey.of(context.source()
                .map(InterpretationSource::of)
                .orElse(InterpretationSource.of("text"))
                .value());
    }
}
