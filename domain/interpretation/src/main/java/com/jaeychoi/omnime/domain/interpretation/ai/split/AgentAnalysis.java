package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.interpretation.ai.AgentReading;
import com.jaeychoi.omnime.domain.interpretation.ai.AnalyzedTeam;
import com.jaeychoi.omnime.domain.interpretation.ai.AskedTeams;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleInterpretationService;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptSource;
import com.jaeychoi.omnime.domain.interpretation.job.AvailableTeams;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;

import lombok.RequiredArgsConstructor;

/**
 * ✦ AI 분석을 에이전트가 할 때 쓰는 두 가지 — 에이전트에게 보낼 글과, 에이전트가 낸 제안 하나를 제안으로 만들기.
 *
 * <p><b>규칙은 분석 길과 하나다.</b> 글은 분석 지시문이 보내는 REFERENCE·ITEM·NOTES와 그 종류 단락이고, 제안은 분석 길이 모델 답을 옮기는
 * 것({@link ScheduleAnalysisReader#eventOf})을 그대로 지나 {@link ScheduleInterpretationService#proposeAnalysis}로 간다 — 대상은 분석한
 * 일정으로 못 박히고, 자동 모드여도 언제나 확인을 받고, 고칠 수 없는 칸·자리 없는 하위 작업·이미 있는 곳은 버린다.
 *
 * <p>일정은 부를 때마다 다시 읽는다. 그사이 지워졌거나 고칠 자리를 잃었으면 제안하지 않는다.
 */
@RequiredArgsConstructor
public final class AgentAnalysis {
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final AnalyzedScheduleLookup schedules;
    private final ScheduleInterpretationService interpretation;
    private final UserTimezoneResolver timezones;
    private final PromptSource prompts;
    private final int maxSuggestions;
    private final int maxSteps;
    private final int maxCourseStops;
    /** 분석한 일정이 모임 일정이면, 그 모임에 지금 새 일정을 만들 수 있는지(멤버이고 진행 중). */
    private final AvailableTeams availableTeams;

    /**
     * 에이전트에게 보낼 글. 일정이 없거나 고칠 수 없으면 비어 있다(모델을 부르지 않는다).
     *
     * @param askedAt 분석을 누른 때. 메모 속 "내일"의 기준이다
     */
    public Optional<String> turnText(UUID userId, UUID scheduleId, String notes, Instant askedAt) {
        Optional<AnalyzedSchedule> found = scheduleId == null ? Optional.empty() : schedules.find(userId, scheduleId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        AnalyzedSchedule schedule = found.get();
        ZonedDateTime at = askedAt.atZone(timezones.timezoneOf(userId));
        PromptCatalog catalog = prompts.current();
        String rules = AnalyzePrompt.section(
                catalog, schedule.kind(), Math.min(maxSteps, schedule.stepRoom()), maxSuggestions);
        return Optional.of(
                "Rules for this item:\n" + rules.strip() + "\n\n" + ScheduleAnalysisReader.input(at, schedule, notes));
    }

    /**
     * 에이전트가 낸 제안 하나 — 분석 지시문 답의 한 줄과 같은 모양({@code type}·{@code confidence}·{@code steps}/{@code item}/
     * {@code set}/{@code course}).
     *
     * @throws NoScheduleFoundException 일정이 없거나, 규칙에 걸려 남는 것이 없다({@code NOTHING_TO_CHANGE})
     */
    public List<ScheduleProposal> suggest(
            UUID userId, UUID scheduleId, String notes, JsonNode suggestion, String promptVersion, String model) {
        AnalyzedSchedule schedule = schedules
                .find(userId, scheduleId)
                .orElseThrow(() -> new NoScheduleFoundException(InterpretationFailureReason.NOTHING_TO_CHANGE));
        ZoneId zone = timezones.timezoneOf(userId);
        ObjectNode event = ScheduleAnalysisReader.eventOf(suggestion, schedule, maxCourseStops, zone);
        if (event == null) {
            throw new NoScheduleFoundException(InterpretationFailureReason.NOTHING_TO_CHANGE);
        }
        ObjectNode root = NODES.objectNode();
        root.putArray("events").add(event);
        root.put("truncated", false);
        AnalyzedTeam team = schedule.team();
        AskedTeams asked = team == null
                ? AskedTeams.none()
                : new AskedTeams(availableTeams.of(userId, List.of(team.teamId())), true);
        List<ScheduleProposal> made = interpretation.proposeAnalysis(
                userId, scheduleId, notes, new AgentReading(root.toString(), model, promptVersion), team, asked);
        if (made.isEmpty()) {
            throw new NoScheduleFoundException(InterpretationFailureReason.NOTHING_TO_CHANGE);
        }
        return made;
    }
}
