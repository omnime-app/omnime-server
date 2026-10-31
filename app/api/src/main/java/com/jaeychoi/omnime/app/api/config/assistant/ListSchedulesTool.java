package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.Collection;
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
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.SharingBadge;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;

import lombok.RequiredArgsConstructor;

/**
 * 기간 안의 회차를 회차마다 한 줄씩 — 앱의 {@code GET /v1/schedules/occurrences}와 같은 재료다(내 일정, 함께하는 일정, 보이는 모임
 * 일정, 회차 예외). 공유 일정에서 가린 칸은 앱처럼 가린다. 낱말을 주면 제목·장소에 그 낱말이 든 것만 남긴다.
 *
 * <p>남이 글을 쓴 일정이 하나라도 실리면 턴을 오염시킨다({@link ScheduleFields#othersTextIfAny}).
 *
 * <p>바꿀 일정을 찾을 때도 이것을 쓴다 — 기간으로 좁혀 보여 주면 모델이 고른다(임베딩으로 대신 찾지 않는다).
 */
@RequiredArgsConstructor
public final class ListSchedulesTool implements AgentTool {
    static final int MAX_ITEMS = 80;

    private static final ToolSpec SPEC = new ToolSpec(
            "list_schedules",
            "List the user's schedules day by day between two dates (inclusive), in the user's time zone. "
                    + "Use it to see what is planned, to find free time, and to find the schedule a change refers to.",
            List.of(
                    ToolParam.text("from", "first day, YYYY-MM-DD"),
                    ToolParam.text("to", "last day, YYYY-MM-DD (at most 92 days after from)"),
                    ToolParam.optionalText("query", "keep only schedules whose title or place contains these words")),
            "일정 보는 중");

    private final ListScheduleOccurrences occurrences;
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
        DayRange range = DayRange.of(input.requireText("from"), input.requireText("to"), zone);
        List<ScheduleOccurrence> found = occurrences.list(userId, range.startAt(), range.endAt(), zone);
        Map<UUID, HiddenFields> hidden = hiddenOf(
                userId, found.stream().map(ScheduleOccurrence::schedule).toList());
        String query = input.text("query")
                .map(text -> text.toLowerCase(Locale.ROOT).strip())
                .orElse("");

        List<ScheduleOccurrence> shown = found.stream()
                .map(occurrence -> hidden.getOrDefault(occurrence.schedule().id(), HiddenFields.none())
                        .applyTo(occurrence))
                .toList();
        List<ScheduleOccurrence> matched =
                shown.stream().filter(occurrence -> matches(occurrence, query)).toList();
        // 낱말이 어느 제목에도 없으면 그 기간의 일정을 모두 돌려준다 — 사람은 "병원"이라 하고 일정은 "연세스마일치과"다(실측 10-31: 일주일 목록을 본
        // 뒤 "그중 병원 가는 거 4시로"에 낱말로만 찾아 빈손이었다). 뜻으로 고르는 것은 모델이, 기간은 말한 그대로다.
        boolean noTitleMatch = !query.isEmpty() && matched.isEmpty() && !shown.isEmpty();
        List<ToolEntity> entities = (noTitleMatch ? shown : matched)
                .stream()
                        .limit(MAX_ITEMS)
                        .map(occurrence -> ScheduleFields.of(occurrence, zone))
                        .toList();
        Map<UUID, String> kinds = members.ownerCategoryTypesOf(
                entities.stream().map(ToolEntity::id).distinct().toList());
        entities = entities.stream()
                .map(entity -> ScheduleFields.withKinds(entity, kinds))
                .toList();
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("count", entities.size());
        if (noTitleMatch) {
            // 뜻으로 고른 대상은 짐작일 수 있다 — 이 턴의 바로 하기는 모두 확인 카드가 된다(자동 모드의 지우기 0.95도).
            context.taint().markGuessed();
            notes.put(
                    "no_title_match",
                    "no title or place has those words; every schedule in the range is listed instead: pick the one"
                            + " that fits by meaning (병원 -> 치과), or say it was not found. Any change to one picked"
                            + " this way waits on a card for the user to confirm");
        }
        if (entities.isEmpty()) {
            // 기간을 잘못 잡았거나 날을 모르는 채 찾았을 수 있다. 지시문에 적어도 모델이 그냥 포기했다(실측 10-28) — 결과에 바로 알린다.
            notes.put("hint", "nothing in this range; search_schedules finds by words across all dates");
        }
        return ScheduleFields.othersTextIfAny(new ToolOutput(entities, notes), members, userId);
    }

    private Map<UUID, HiddenFields> hiddenOf(UUID userId, Collection<Schedule> schedules) {
        Map<UUID, Schedule> unique = new LinkedHashMap<>();
        schedules.forEach(schedule -> unique.putIfAbsent(schedule.id(), schedule));
        Map<UUID, HiddenFields> hidden = new LinkedHashMap<>();
        for (Map.Entry<UUID, SharingBadge> badge :
                viewSchedule.badgesOf(userId, unique.values()).entrySet()) {
            hidden.put(badge.getKey(), badge.getValue().hidden());
        }
        return hidden;
    }

    private static boolean matches(ScheduleOccurrence occurrence, String query) {
        if (query.isEmpty()) {
            return true;
        }
        String haystack =
                (nullToEmpty(occurrence.title()) + " " + nullToEmpty(occurrence.location())).toLowerCase(Locale.ROOT);
        for (String word : query.split("\\s+")) {
            if (!haystack.contains(word)) {
                return false;
            }
        }
        return true;
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }
}
