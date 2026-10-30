package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.history.ListScheduleEditHistory;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditChange;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditEntry;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditValue;
import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;

import lombok.RequiredArgsConstructor;

/**
 * 일정의 수정 기록("누가 바꿨어?") — 앱의 수정 기록과 같은 {@link ListScheduleEditHistory}다. 가린 칸은 그 유스케이스가 이미 뺀다. 바꾼
 * 사람은 이름으로만 가고, 나와 차단 사이인 사람은 이름을 싣지 않는다(앱처럼).
 */
@RequiredArgsConstructor
public final class GetEditHistoryTool implements AgentTool {
    /** 한 번에 보는 줄 수. "누가 언제 바꿨나"에는 최근 것이면 된다. */
    static final int LIMIT = 10;

    private static final ToolSpec SPEC = new ToolSpec(
            "get_edit_history",
            "Recent edits of a schedule: who changed what and when, newest first.",
            List.of(ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the schedule")),
            "수정 기록 보는 중");

    private final ListScheduleEditHistory history;
    private final ScheduleMembers members;
    private final BlockedPeople blockedPeople;
    private final UserTimezoneResolver timezones;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    /** 다른 사람이 지은 이름·제목·닉네임을 낸다 — 턴을 오염시킨다({@code TurnTaint}). */
    @Override
    public boolean surfacesOthersText() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID me = context.principal().userId();
        UUID scheduleId = input.ref("schedule");
        List<ScheduleEditEntry> entries;
        try {
            entries = history.list(me, scheduleId, null, LIMIT).content();
        } catch (ScheduleNotFoundException | SchedulePermissionDeniedException hidden) {
            return ToolOutput.note("not_shown", "NOT_FOUND");
        }
        Set<UUID> blocked = blockedPeople.of(me);
        Map<UUID, String> names = members.nicknamesOf(
                entries.stream().map(ScheduleEditEntry::editorId).distinct().toList());
        ZoneId zone = timezones.timezoneOf(me);
        List<Map<String, Object>> lines = entries.stream()
                .map(entry -> {
                    Map<String, Object> line = new LinkedHashMap<>();
                    line.put(
                            "when",
                            entry.at()
                                    .atZone(zone)
                                    .toLocalDateTime()
                                    .withSecond(0)
                                    .withNano(0)
                                    .toString());
                    line.put("who", whoOf(entry.editorId(), me, blocked, names));
                    line.put("kind", entry.kind().name());
                    line.put(
                            "changes",
                            entry.changes().stream()
                                    .map(GetEditHistoryTool::changeOf)
                                    .toList());
                    return line;
                })
                .toList();
        return ToolOutput.of(List.of(new ToolEntity(AssistantKinds.SCHEDULE, scheduleId, Map.of("edits", lines))));
    }

    private static String whoOf(UUID editor, UUID me, Set<UUID> blocked, Map<UUID, String> names) {
        if (editor == null || blocked.contains(editor)) {
            return "";
        }
        return editor.equals(me) ? "me" : names.getOrDefault(editor, "");
    }

    private static Map<String, Object> changeOf(ScheduleEditChange change) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("field", change.field().name());
        line.put("before", valueOf(change.before()));
        line.put("after", valueOf(change.after()));
        return line;
    }

    /** 값의 차 있는 칸만. */
    private static Map<String, Object> valueOf(ScheduleEditValue value) {
        Map<String, Object> shown = new LinkedHashMap<>();
        if (value == null) {
            return shown;
        }
        putIf(shown, "title", value.title());
        putIf(shown, "location", value.location());
        putIf(shown, "start", value.startAt());
        putIf(shown, "end", value.endAt());
        putIf(shown, "all_day", value.allDay());
        putIf(shown, "repeat", value.recurrence());
        putIf(shown, "repeat_weekdays", value.recurrenceWeekdays());
        putIf(shown, "repeat_until", value.recurrenceEndAt());
        putIf(shown, "kind", value.categoryType());
        putIf(shown, "steps", value.stepTitles());
        putIf(shown, "occurrence", value.occurrenceDate());
        putIf(shown, "cancelled", value.cancelled());
        return shown;
    }

    private static void putIf(Map<String, Object> into, String key, Object value) {
        if (value != null) {
            into.put(key, value.toString());
        }
    }
}
