package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.interpretation.ai.AgentPlannedEvent;
import com.jaeychoi.omnime.domain.interpretation.ai.AskedTeams;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleInterpretationService;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;

import lombok.RequiredArgsConstructor;

/**
 * 제안 도구들이 함께 쓰는 창구. 모델이 준 값을 해석 결과의 모양으로 옮겨 {@link ScheduleInterpretationService#proposeForAgent}에
 * 넘긴다 — 중복·확인 사유·신뢰도 하한·자동 반영은 거기 규칙 그대로다. 캘린더를 직접 고치지 않는다.
 *
 * <p>요청에 올린 사진은 제안마다 근거로 붙는다({@link TurnPhotos}).
 *
 * <p>남의 글을 읽은 턴({@link ToolContext#tainted})의 제안은 자동화 설정과 상관없이 확인 카드로 남는다 — 지우기·바꾸기를 숨은 지시가 바로 넣지
 * 못하게.
 *
 * <p>메신저의 모임 방에서 온 실행이면 해석 길의 모임 연동과 같다({@link MessengerRooms}) — 새 일정만 그 모임의 제안이 된다.
 *
 * <p>시각은 그 사람의 시간대로 받은 "날짜T시각"을 서버가 오프셋 시각으로 바꾼다. 신뢰도는 0~100의 정수로 받는다.
 */
@RequiredArgsConstructor
public final class ProposalDesk {

    private final ScheduleInterpretationService interpretation;
    private final UserTimezoneResolver timezones;
    private final MessengerRooms rooms;
    private final TurnPhotos photos;
    private final RosterShiftWrites shifts;

    /** 메신저 모임 방에서 온 실행인가 — 그 제안은 모임 일정과 견주므로 개인 달력의 중복을 보지 않는다. */
    boolean fromTeamRoom(ToolContext context) {
        return rooms.teamRouteOf(context).isPresent();
    }

    ZoneId zoneOf(ToolContext context) {
        return timezones.timezoneOf(context.principal().userId());
    }

    /** 모델이 낸 일을 제안으로. 성립하지 않으면 거절이 아니라 까닭을 덧말로 돌려준다 — 모델이 사람에게 말할 거리다. */
    ToolOutput propose(
            ToolContext context,
            ObjectNode event,
            Optional<UUID> target,
            Optional<LocalDate> occurrence,
            boolean wholeSeries) {
        return propose(context, event, target, occurrence, wholeSeries, AskedTeams.none());
    }

    /** 그 일정이 근무면 일정 쪽 쓰기를 하지 않는다는 결과({@link RosterShiftWrites}) — 도구가 자기 판단보다 먼저 묻는다. */
    Optional<ToolOutput> refusedIfShift(ToolContext context, UUID scheduleId) {
        return shifts.refusedIfShift(context, scheduleId);
    }

    /** 자기 알림만 바꾸는 변경은 근무여도 지나간다({@link RosterShiftWrites#refusedIfShift(ToolContext, UUID, boolean)}). */
    Optional<ToolOutput> refusedIfShift(ToolContext context, UUID scheduleId, boolean ownReminders) {
        return shifts.refusedIfShift(context, scheduleId, ownReminders);
    }

    /**
     * 그 사람의 알림만 바꾸는 변경인가 — 변경({@code UPDATE})의 {@code changes}가 설정의 알림 하나뿐이다. 근무도 이것만은 지나간다
     * ({@link RosterShiftWrites}).
     */
    static boolean changesOnlyReminders(ObjectNode event) {
        JsonNode changes = event.path("changes");
        JsonNode settings = changes.path("settings");
        return "UPDATE".equals(event.path("action").asText())
                && changes.size() == 1
                && settings.size() == 1
                && settings.has("reminders");
    }

    /** 고른 모임에 만드는 새 일정 — 모임마다 모임 일정 제안이 된다. 모임은 이 사람이 지금 모임 일정을 만들 수 있는 것으로 걸러 둔 것이다. */
    ToolOutput proposeInTeams(ToolContext context, ObjectNode event, AskedTeams asked) {
        return propose(context, event, Optional.empty(), Optional.empty(), false, asked);
    }

    private ToolOutput propose(
            ToolContext context,
            ObjectNode event,
            Optional<UUID> target,
            Optional<LocalDate> occurrence,
            boolean wholeSeries,
            AskedTeams asked) {
        // 근무는 일정 쪽 쓰기로 다루지 않는다 — 카드도 자동 반영도 없이 근무표의 길을 가리킨다.
        if (target.isPresent()) {
            Optional<ToolOutput> shift = shifts.refusedIfShift(context, target.get(), changesOnlyReminders(event));
            if (shift.isPresent()) {
                return shift.get();
            }
        }
        ZoneId zone = zoneOf(context);
        AgentPlannedEvent planned = new AgentPlannedEvent(
                        event,
                        target,
                        occurrence.map(day -> day.atStartOfDay(zone).toOffsetDateTime()),
                        occurrence.map(day -> day.plusDays(1).atStartOfDay(zone).toOffsetDateTime()),
                        wholeSeries)
                .withPhotos(photos.of(context))
                .askingFirst(context.tainted() || context.guessedTarget());
        List<ScheduleProposal> made;
        try {
            made = interpretation.proposeForAgent(
                    context.principal().userId(),
                    context.source().map(InterpretationSource::of).orElse(null),
                    context.principal().connectionId().orElse(null),
                    context.original(),
                    planned,
                    "agent:" + context.agentKey(),
                    "agent",
                    asked,
                    rooms.teamRouteOf(context).orElse(null));
        } catch (NoScheduleFoundException nothing) {
            return ToolOutput.note("not_proposed", nothing.reason().name());
        }
        made.forEach(proposal -> context.trail().produced(AssistantKinds.PROPOSAL, proposal.id()));
        if (made.stream()
                .anyMatch(proposal -> proposal.ofTeam() && !proposal.team().asked())) {
            // 모임 연동 방의 제안은 개인 제안이 아니라 참조로 내주지 않는다(관문이 개인 것만 보인다). 만들었다는 것만 알린다 — 0건으로
            // 보이면 모델이 실패로 읽는다(실측 10-28).
            return ToolOutput.note("proposed", made.size());
        }
        return ToolOutput.of(
                made.stream().map(proposal -> entityOf(proposal, zone)).toList());
    }

    /**
     * 카드 하나 — 제목과 언제를 함께 싣는다. 회원은 다음 말에서 카드를 이름으로 가리킨다("숲 체험은 11시야", "해님반 것은 빼 줘") — 종류와
     * 상태만 있으면 어느 참조가 어느 행사인지 모델이 모른다(실측 11-02: "p1은 뺐는데 나머지 7개는 확인할 수 없어요").
     */
    static ToolEntity entityOf(ScheduleProposal proposal, ZoneId zone) {
        Map<String, Object> fields = new LinkedHashMap<>();
        ScheduleDraft draft = proposal.proposedSchedule();
        if (draft != null) {
            if (draft.title() != null && !draft.title().isBlank()) {
                fields.put("title", draft.title());
            }
            ScheduleFields.when(fields, draft.startAt(), null, Boolean.TRUE.equals(draft.allDay()), zone);
        }
        fields.put("type", proposal.type().name());
        // 반복 일정의 한 회차를 가리켰으면 그 회차의 날 — 답 글이 카드와 같은 회차를 말하게(2026-11-07: 답은 "11월 3일", 카드는 11월 5일).
        if (proposal.targetSearch() != null) {
            proposal.targetSearch().snapshots().values().stream()
                    .map(snapshot -> snapshot.occurrenceDate())
                    .filter(java.util.Objects::nonNull)
                    .findFirst()
                    .ifPresent(day -> fields.put("occurrence", day.toString()));
        }
        fields.put("applied", proposal.status() == ProposalStatus.ACCEPTED);
        if (proposal.reviewReason() != null) {
            fields.put("waiting_because", proposal.reviewReason().name());
        }
        return new ToolEntity(AssistantKinds.PROPOSAL, proposal.id(), fields);
    }

    static double confidenceOf(ToolInput input) {
        long percent = input.integer("confidence").orElseThrow();
        if (percent < 0 || percent > 100) {
            throw ToolRejectedException.invalidInput("confidence must be 0-100");
        }
        return percent / 100.0;
    }

    /** "2026-11-04T19:00"(시각) 또는 "2026-11-04"(종일)을 그 사람의 시간대로. */
    static OffsetDateTime timeOf(String value, ZoneId zone, String field) {
        try {
            if (value.length() <= 10) {
                return LocalDate.parse(value).atStartOfDay(zone).toOffsetDateTime();
            }
            return LocalDateTime.parse(value).atZone(zone).toOffsetDateTime();
        } catch (DateTimeParseException wrong) {
            throw ToolRejectedException.invalidInput(field + " must look like 2026-11-04T19:00 or 2026-11-04");
        }
    }

    /**
     * 바꾸기 도구의 새 날 칸({@code new_date}, 음력이면 {@code new_start}도) — 양력 날, 또는 말한 그대로의 음력 날("음력 9월 21일"). 음력이면
     * 오늘부터 처음 오는 그 날을 {@code date}로, 함께 적은 시각을 {@code timeOfDay}로, 음력 날을 {@code lunar}로 싣는다 — 반영할 때 대상의
     * 반복에 맞춰 음력 일정으로 둔다. 음력을 셈하는 일은 모델이 아니라 서버가 한다.
     *
     * @return 음력 날을 실었는가
     */
    static boolean putLunarDate(Optional<String> value, String field, LocalDate today, ObjectNode changes) {
        Optional<LunarDay.Written> written = value.flatMap(said -> LunarDay.written(said, field));
        if (written.isEmpty()) {
            return false;
        }
        LunarDay.Start start = written.get().startFrom(today, field);
        changes.put("date", start.date().toString());
        written.get().time().ifPresent(time -> changes.put("timeOfDay", time.toString()));
        changes.putObject("lunar")
                .put("calendar", start.lunar().calendar().name())
                .put("month", start.lunar().month())
                .put("day", start.lunar().day())
                .put("leap", start.lunar().leap());
        return true;
    }

    static Optional<LocalDate> dayOf(Optional<String> value, String field) {
        try {
            return value.map(LocalDate::parse);
        } catch (DateTimeParseException wrong) {
            throw ToolRejectedException.invalidInput(field + " must be a date like 2026-11-04");
        }
    }

    /** 반복 요일을 해석 길의 모양(1=월..7=일)으로 싣는다. 비었으면 싣지 않는다. */
    static void putWeekdays(List<String> days, ObjectNode into) {
        if (days.isEmpty()) {
            return;
        }
        var array = into.putArray("recurrenceWeekdays");
        for (String day : days) {
            try {
                array.add(Integer.parseInt(day.strip()));
            } catch (NumberFormatException wrong) {
                throw ToolRejectedException.invalidInput("repeat_weekdays must be numbers 1-7");
            }
        }
    }

    /** 반복이 끝나는 날은 그날 끝까지(그 사람의 시간대) — 그날의 회차가 든다. */
    static void putRepeatUntil(Optional<String> day, ZoneId zone, ObjectNode into) {
        dayOf(day, "repeat_until")
                .ifPresent(last -> into.put(
                        "recurrenceEndAt",
                        last.atTime(23, 59).atZone(zone).toOffsetDateTime().toString()));
    }

    /** 코스 줄을 해석 길의 모양({@code courseStops})으로. 이름이 없으면 장소를 이름으로 쓰고, 둘 다 없는 줄은 버린다. */
    static void putCourseStops(List<String> lines, int maxCourseStops, ObjectNode schedule) {
        if (lines.isEmpty()) {
            return;
        }
        var stops = schedule.putArray("courseStops");
        for (String line : lines) {
            CourseStopLine parsed = CourseStopLine.of(line);
            String title = parsed.title();
            if (title.isEmpty()) {
                continue;
            }
            if (stops.size() == maxCourseStops) {
                schedule.put("courseTruncated", true);
                break;
            }
            ObjectNode stop = stops.addObject().put("title", title);
            if (!parsed.day().isEmpty()) {
                stop.put("day", parsed.day());
            }
            if (!parsed.time().isEmpty()) {
                stop.put("time", parsed.time());
            }
            if (!parsed.place().isEmpty()) {
                stop.put("location", parsed.place());
            }
        }
    }
}
