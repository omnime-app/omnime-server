package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.schedule.deletion.DeletedSchedule;
import com.jaeychoi.omnime.domain.schedule.deletion.ListDeletedSchedules;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;

import lombok.RequiredArgsConstructor;

/**
 * 최근 지운 일정("어제 취소한 그 일정 다시 잡혔어"). 내가 지운 내 일정만 — 앱에서 지운 것과 제안으로 지운 것. 함께하던 사람이 지운
 * 일정은 보이지 않는다(앱도 보여 주지 않는다). 결과는 지운 일정 참조({@code d1})라 일정 도구로는 쓰지 못하고 되살리기 카드만 받는다. 지우기 전에 남이
 * 고친 일정이 실리면 턴을 오염시킨다({@link ScheduleFields#othersTextIfAny}).
 */
@RequiredArgsConstructor
public final class ListDeletedSchedulesTool implements AgentTool {
    /** 지운 지 이만큼까지 본다. */
    static final int MAX_DAYS = 30;

    static final int LIMIT = 20;

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm (E)", Locale.ENGLISH);

    private static final ToolSpec SPEC = new ToolSpec(
            "list_deleted_schedules",
            "List schedules the user deleted or cancelled recently, newest first. Use before propose_restore with a"
                    + " schedule.",
            List.of(
                    ToolParam.optionalText("query", "words in the title or place"),
                    ToolParam.optionalInteger("days", "how many days back by when it was deleted, 1-30 (default 30)")),
            "지운 일정 찾는 중");

    private final ListDeletedSchedules listDeletedSchedules;
    private final UserTimezoneResolver timezones;
    private final ScheduleMembers members;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID userId = context.principal().userId();
        long days = input.integer("days").orElse((long) MAX_DAYS);
        if (days < 1 || days > MAX_DAYS) {
            throw ToolRejectedException.invalidInput("days must be 1-30");
        }
        ZoneId zone = timezones.timezoneOf(userId);
        List<ToolEntity> found =
                listDeletedSchedules
                        .recent(
                                userId,
                                Duration.ofDays(days),
                                input.text("query").orElse(""),
                                LIMIT)
                        .stream()
                        .map(deleted -> entityOf(deleted, zone))
                        .toList();
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("count", found.size());
        return ScheduleFields.othersTextIfAny(new ToolOutput(found, notes), members, userId);
    }

    private static ToolEntity entityOf(DeletedSchedule deleted, ZoneId zone) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", deleted.title() == null ? "" : deleted.title());
        ScheduleFields.when(fields, deleted.startAt(), deleted.endAt(), deleted.allDay(), zone);
        // 근무표가 지운 근무는 장소를 싣지 않는다 — 근무표를 짠 사람의 글이다(ScheduleFields#withoutFreeText).
        if (deleted.via() != ScheduleDeletedVia.ROSTER
                && deleted.location() != null
                && !deleted.location().isBlank()) {
            fields.put("location", deleted.location());
        }
        fields.put("repeats", deleted.repeats());
        fields.put("deleted", deleted.deletedAt().atZone(zone).format(WHEN));
        return new ToolEntity(AssistantKinds.DELETED_SCHEDULE, deleted.id(), fields);
    }
}
