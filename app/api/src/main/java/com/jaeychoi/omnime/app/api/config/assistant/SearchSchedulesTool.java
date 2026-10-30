package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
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
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.SharingBadge;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.SearchSchedules;

import lombok.RequiredArgsConstructor;

/**
 * 날짜를 모를 때 낱말로 찾기 — 앱의 검색({@code GET /v1/schedules/search})과 같은 조회다. "치과 예약 취소해 줘"처럼 언제인지 말하지
 * 않은 일정을 찾는다. 남이 글을 쓴 일정이 실리면 턴을 오염시킨다({@link ScheduleFields#othersTextIfAny}).
 */
@RequiredArgsConstructor
public final class SearchSchedulesTool implements AgentTool {
    static final int LIMIT = 20;

    private static final ToolSpec SPEC = new ToolSpec(
            "search_schedules",
            "Search the user's schedules by words when the date is unknown.",
            List.of(
                    ToolParam.text("query", "words in the title or place"),
                    ToolParam.optionalText("period", "upcoming, past, or all (default upcoming)")),
            "일정 찾는 중");

    private final SearchSchedules searchSchedules;
    private final ViewSchedule viewSchedule;
    private final UserTimezoneResolver timezones;
    private final ScheduleMembers members;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID userId = context.principal().userId();
        ZoneId zone = timezones.timezoneOf(userId);
        SchedulePeriod period = periodOf(input.text("period").orElse("upcoming"));
        List<Schedule> found = searchSchedules
                .search(userId, new ScheduleSearchCriteria(input.requireText("query"), null, period), null, LIMIT)
                .content();
        Map<UUID, SharingBadge> badges = viewSchedule.badgesOf(userId, found);
        List<ToolEntity> entities = found.stream()
                .map(schedule -> {
                    SharingBadge badge = badges.get(schedule.id());
                    return (badge == null ? HiddenFields.none() : badge.hidden()).applyTo(schedule);
                })
                .map(schedule -> ScheduleFields.of(schedule, zone))
                .toList();
        Map<UUID, String> kinds = members.ownerCategoryTypesOf(
                entities.stream().map(ToolEntity::id).toList());
        entities = entities.stream()
                .map(entity -> ScheduleFields.withKinds(entity, kinds))
                .toList();
        Map<String, Object> notes = new java.util.LinkedHashMap<>();
        notes.put("count", entities.size());
        if (entities.isEmpty() && period == SchedulePeriod.UPCOMING) {
            // 지난 일정의 시각을 이어받으려다 앞으로의 일정만 찾고 포기했다(실측 2026-10-28) — 결과에 바로 알린다.
            notes.put("hint", "nothing upcoming; past schedules need period all");
        }
        return ScheduleFields.othersTextIfAny(new ToolOutput(entities, notes), members, userId);
    }

    private static SchedulePeriod periodOf(String value) {
        try {
            return SchedulePeriod.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw ToolRejectedException.invalidInput("period must be upcoming, past, or all");
        }
    }
}
