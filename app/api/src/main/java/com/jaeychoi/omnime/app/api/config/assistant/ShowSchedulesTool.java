package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
import com.jaeychoi.omnime.domain.interpretation.view.CalendarEntry;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewAnswer;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewLookup;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewRepository;
import com.jaeychoi.omnime.domain.interpretation.view.ViewConditions;
import com.jaeychoi.omnime.domain.interpretation.view.ViewKind;
import com.jaeychoi.omnime.domain.interpretation.view.ViewStatus;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;

import lombok.RequiredArgsConstructor;

/**
 * 달력에 물은 말("이번 주 일정 뭐야", "남은 할 일")의 목록 카드. 찾은 조건을 이 턴의 보기 답({@link CalendarViewAnswer} — 앞 5줄 + 전부의
 * 수)으로 남기면 대화가 그 카드를 그리고 "N개 더 보기"는 같은 조건으로 서버가 20줄씩 준다({@code GET
 * /v1/ai-conversation/{requestId}/view/items}, AI를 부르지 않는다). 목록은 모델의 글자 상한에 잘리지 않는다 — 모델은 한두 문장만
 * 쓴다(사용자 승인 2026-10-28).
 *
 * <p>찾는 길은 대화 보기와 같다({@link CalendarViewLookup}·{@link ViewConditions#matches}) — 앱의 달력 목록과 같은 유스케이스다. 한
 * 턴에 둘을 부르면 뒤의 것이 남는다. 모델에게도 앞 {@value #SHOWN_TO_MODEL}줄과 전부의 수를 돌려준다. 그 줄에 남이 글을 쓴 일정이 있으면 턴을
 * 오염시킨다({@link ScheduleFields#othersTextIfAny}).
 */
@RequiredArgsConstructor
public final class ShowSchedulesTool implements AgentTool {
    static final int SHOWN_TO_MODEL = 20;

    private static final ToolSpec SPEC = new ToolSpec(
            "show_schedules",
            "Show the user a list card of their schedules between two dates (inclusive), optionally only those with "
                    + "these words in the title, of these kinds, or open/done. The app shows the whole list with paging; "
                    + "you get the count and the first items.",
            List.of(
                    ToolParam.text("from", "first day, YYYY-MM-DD"),
                    ToolParam.text("to", "last day, YYYY-MM-DD (at most 92 days after from)"),
                    ToolParam.optionalText("query", "words the title contains"),
                    ToolParam.texts("kinds", "PLAIN, TODO, CHALLENGE, ANNIVERSARY or ITINERARY; empty means all"),
                    ToolParam.optionalText("status", "OPEN (not done yet) or DONE, for TODO and CHALLENGE")),
            "일정 목록 만드는 중");

    private final CalendarViewLookup calendar;
    private final CalendarViewRepository views;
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
        List<ViewKind> kinds = new ArrayList<>();
        for (String kind : input.texts("kinds")) {
            kinds.add(ViewKind.of(kind)
                    .orElseThrow(() -> ToolRejectedException.invalidInput(
                            "kinds are PLAIN, TODO, CHALLENGE, " + "ANNIVERSARY or ITINERARY")));
        }
        ViewStatus status = input.text("status")
                .map(said -> ViewStatus.of(said)
                        .orElseThrow(() -> ToolRejectedException.invalidInput("status is OPEN or DONE")))
                .orElse(null);
        ViewConditions conditions = new ViewConditions(
                range.from(), range.to().plusDays(1), kinds, input.text("query").orElse(null), status, false);
        List<CalendarEntry> matched = calendar.within(userId, range.startAt(), range.endAt()).stream()
                .filter(conditions::matches)
                .toList();
        context.requestId()
                .ifPresent(request -> views.save(
                        request,
                        new CalendarViewAnswer(
                                conditions,
                                matched.size(),
                                matched.stream()
                                        .limit(CalendarViewAnswer.SHOWN)
                                        .map(CalendarEntry::item)
                                        .toList())));
        List<ToolEntity> entities = matched.stream()
                .limit(SHOWN_TO_MODEL)
                .map(entry -> entityOf(entry, zone))
                .toList();
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("total", matched.size());
        notes.put("shown_to_user", "a list card with all of them under your answer");
        return ScheduleFields.othersTextIfAny(new ToolOutput(entities, notes), members, userId);
    }

    private static ToolEntity entityOf(CalendarEntry entry, ZoneId zone) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", entry.title() == null ? "" : entry.title());
        ScheduleFields.when(fields, entry.startAt(), entry.endAt(), entry.allDay(), zone);
        fields.put("kind", entry.kind() == null ? "PLAIN" : entry.kind().name());
        if (entry.checkable()) {
            fields.put("done", entry.completed());
        }
        return new ToolEntity(AssistantKinds.SCHEDULE, entry.scheduleId(), fields);
    }
}
