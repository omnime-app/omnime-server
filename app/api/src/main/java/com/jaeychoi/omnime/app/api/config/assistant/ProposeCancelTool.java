package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;

import lombok.RequiredArgsConstructor;

/**
 * 고르고 난 일정을 취소하자는 제안. 자동 모드에서 확신이 0.95를 넘으면 바로 지운다(2026-10-29) — 지운 일정은 "지웠어요" 카드와 제안
 * 되돌리기(7일)로 남는다. 메신저에서 온 취소·여러 건·"전부"·반복 계열은 묻는다.
 *
 * <p>모임 에이전트도 이 도구로 모임 일정을 지운다(2026-10-29 실측: 지울 도구가 없어 "삭제할 수 없어요"라 하거나 새 일정 카드를 만들었다).
 * 모임 일정은 남에게 닿아 언제나 카드이고, 확인하면 앱의 삭제와 같은 길로 지워 참여자에게 알림이 간다. 지우기는 만든 사람만이라 — 앱에서
 * 참여자의 삭제는 나가기다 — 모임 일정을 만든 사람이 아니면 제안하지 않고 {@value #ONLY_THE_SCHEDULE_CREATOR_DELETES}를 돌려준다.
 */
@RequiredArgsConstructor
public final class ProposeCancelTool implements AgentTool {
    static final String ONLY_THE_SCHEDULE_CREATOR_DELETES = "ONLY_THE_SCHEDULE_CREATOR_DELETES";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_cancel",
            "Propose cancelling a schedule found earlier. Applied right away only when the user's settings allow it and"
                    + " you are sure; otherwise the user confirms it on a card.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the schedule to cancel"),
                    ToolParam.optionalText(
                            "occurrence_date", "for a repeating schedule, which day's occurrence (YYYY-MM-DD)"),
                    ToolParam.flag("whole_series", "true to cancel every occurrence"),
                    ToolParam.integer("confidence", "0-100")),
            "취소 제안 만드는 중");

    private final ProposalDesk desk;
    private final ObjectMapper json;
    private final ResolveScheduleAccess access;
    private final OccurrenceCheck occurrences;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public boolean proposes() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID schedule = input.ref("schedule");
        Optional<ToolOutput> shift = desk.refusedIfShift(context, schedule);
        if (shift.isPresent()) {
            return shift.get();
        }
        if (isSomeoneElsesTeamSchedule(context.principal().userId(), schedule)) {
            return ToolOutput.note("not_proposed", ONLY_THE_SCHEDULE_CREATOR_DELETES);
        }
        ObjectNode event =
                json.createObjectNode().put("action", "CANCEL").put("confidence", ProposalDesk.confidenceOf(input));
        Optional<LocalDate> occurrence = ProposalDesk.dayOf(input.text("occurrence_date"), "occurrence_date");
        boolean wholeSeries = input.bool("whole_series").orElse(false);
        Optional<ToolOutput> mismatch =
                occurrences.refusal(context, schedule, occurrence, wholeSeries, Optional.empty(), desk.zoneOf(context));
        if (mismatch.isPresent()) {
            return mismatch.get();
        }
        return desk.propose(context, event, Optional.of(schedule), occurrence, wholeSeries);
    }

    /** 관문이 이미 보이는 일정으로 푼 참조다. 개인 일정의 함께하는 사람은 지금처럼 제안 규칙이 가른다. */
    private boolean isSomeoneElsesTeamSchedule(UUID userId, UUID schedule) {
        try {
            ScheduleAccess granted = access.of(userId, schedule);
            return granted.teamPlace().isPresent() && !granted.isOwner();
        } catch (ScheduleNotFoundException gone) {
            return false;
        }
    }
}
