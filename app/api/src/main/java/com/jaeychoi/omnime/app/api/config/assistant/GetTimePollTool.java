package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollPerson;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollRecommendation;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollView;

import lombok.RequiredArgsConstructor;

/**
 * 일정 조율 하나 — 후보 날짜·시간, 내 답, 답한 수, 아직 안 한 사람, 가장 많이 되는 때 몇 개. 앱의 조율 화면과 같은 값이다. 사람은 이름으로만
 * 가고 나와 차단 사이인 사람은 빠진다.
 */
@RequiredArgsConstructor
public final class GetTimePollTool implements AgentTool {
    /** 싣는 추천 수. "언제가 제일 좋아?"에는 이만큼이면 된다. */
    static final int BEST = 3;

    private static final ToolSpec SPEC = new ToolSpec(
            "get_time_poll",
            "Show one time poll: candidate days and hours, the user's answer, who has not answered, and the times "
                    + "most members can make.",
            List.of(ToolParam.ref("poll", AssistantKinds.POLL, "the time poll")),
            "일정 조율 보는 중");

    private final PollDesk desk;
    private final BlockedPeople blockedPeople;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Optional<TimePollView> found = desk.view(context, input.ref("poll"));
        if (found.isEmpty()) {
            return ToolOutput.note("not_shown", "NOT_FOUND");
        }
        TimePollView view = found.get();
        TimePoll poll = view.poll();
        ZoneId zone = desk.zoneOf(context);
        Set<UUID> blocked = blockedPeople.of(context.principal().userId());
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", poll.title());
        fields.put("status", poll.status().name());
        fields.put("unit", poll.unit().name());
        fields.put(
                "candidate_days",
                PollDesk.candidatesOf(poll).stream().map(Object::toString).toList());
        if (poll.windowStart() != null) {
            fields.put("hours", poll.windowStart() + "-" + poll.windowEnd());
            fields.put("duration_minutes", poll.durationMinutes());
        }
        if (poll.deadlineAt() != null) {
            fields.put(
                    "deadline", poll.deadlineAt().atZone(zone).toLocalDateTime().toString());
        }
        fields.put(
                "my_times",
                orEmpty(view.myCells()).stream()
                        .map(cell -> PollDesk.textOf(cell, zone))
                        .toList());
        fields.put("answered", view.answeredCount() + "/" + view.memberCount());
        fields.put("not_answered", namesOf(view.pending(), blocked));
        fields.put(
                "best",
                orEmpty(view.recommendations()).stream()
                        .limit(BEST)
                        .map(best -> bestOf(best, zone, blocked))
                        .toList());
        // 남이 지은 제목과 남의 닉네임만 남의 글이다 — 내가 만든 조율의 제목·내 이름·수·시각은 아니다(TurnTaint). 사람이 말한 그대로의 글이면 새로 읽은
        // 것이 없다.
        UUID me = context.principal().userId();
        List<String> others = new ArrayList<>();
        if (!me.equals(poll.createdBy())) {
            others.add(poll.title());
        }
        others.addAll(othersNames(view.pending(), blocked, me));
        orEmpty(view.recommendations()).stream()
                .limit(BEST)
                .forEach(best -> others.addAll(othersNames(best.available(), blocked, me)));
        return ToolOutput.of(List.of(new ToolEntity(AssistantKinds.POLL, poll.id(), fields)))
                .withOthersText(context, others);
    }

    private static List<String> othersNames(List<TimePollPerson> people, Set<UUID> blocked, UUID me) {
        return people == null
                ? List.of()
                : people.stream()
                        .filter(person -> !blocked.contains(person.userId()) && !me.equals(person.userId()))
                        .map(TimePollPerson::name)
                        .toList();
    }

    private static Map<String, Object> bestOf(TimePollRecommendation best, ZoneId zone, Set<UUID> blocked) {
        Map<String, Object> line = new LinkedHashMap<>();
        var cells = best.block().cells();
        line.put("from", PollDesk.textOf(cells.getFirst(), zone));
        var last = cells.getLast();
        // 시간대 칸은 시작 시각이라 끝은 30분 뒤다.
        line.put(
                "to",
                last.day() != null
                        ? last.day().toString()
                        : last.slotStart()
                                .plusSeconds(30 * 60)
                                .atZone(zone)
                                .toLocalDateTime()
                                .toString());
        line.put("can_make", namesOf(best.available(), blocked));
        return line;
    }

    /** 화면에 그릴 것이 없는 칸(만든 사람이 아니면 추천이 없다 등)은 비어 온다. */
    private static <T> List<T> orEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }

    private static List<String> namesOf(List<TimePollPerson> people, Set<UUID> blocked) {
        return people == null
                ? List.of()
                : people.stream()
                        .filter(person -> !blocked.contains(person.userId()))
                        .map(TimePollPerson::name)
                        .toList();
    }
}
