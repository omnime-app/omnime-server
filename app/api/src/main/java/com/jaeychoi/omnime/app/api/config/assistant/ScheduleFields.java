package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;

/**
 * 일정 하나를 모델에게 보일 칸으로. 앱 목록이 그 사람에게 보여 주는 칸만 담는다 — 가린 칸({@code HiddenFields})은 부르는 쪽이
 * 먼저 지운 것을 받는다. 시각은 그 사람의 시간대로 적는다.
 */
final class ScheduleFields {
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm (E)", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd (E)", Locale.ENGLISH);

    private ScheduleFields() {}

    static ToolEntity of(ScheduleOccurrence occurrence, ZoneId zone) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", nullToEmpty(occurrence.title()));
        when(fields, occurrence.startAt(), occurrence.endAt(), occurrence.allDay(), zone);
        location(fields, occurrence.location());
        fields.put("repeats", occurrence.schedule().recurrence() != ScheduleRecurrence.NONE);
        return new ToolEntity(AssistantKinds.SCHEDULE, occurrence.schedule().id(), fields);
    }

    static ToolEntity of(Schedule schedule, ZoneId zone) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", nullToEmpty(schedule.title()));
        when(fields, schedule.startAt(), schedule.endAt(), schedule.allDay(), zone);
        location(fields, schedule.location());
        fields.put("repeats", schedule.recurrence() != ScheduleRecurrence.NONE);
        return new ToolEntity(AssistantKinds.SCHEDULE, schedule.id(), fields);
    }

    /**
     * 일정의 성격(PLAIN·TODO·CHALLENGE·ANNIVERSARY·ITINERARY)을 더한 칸. 할 일인지 알아야 완료 체크·하위 작업을 고를 수 있다 — 빠져
     * 있어 "보고서 다 했어"에 할 일을 두고도 할 일이 아니라고 답했다(실측 2026-10-28). 성격은 주인의 종류에서 온다.
     */
    static ToolEntity withKinds(ToolEntity entity, Map<UUID, String> kinds) {
        Map<String, Object> fields = new LinkedHashMap<>(entity.fields());
        fields.put("kind", kinds.getOrDefault(entity.id(), "PLAIN"));
        return new ToolEntity(entity.kind(), entity.id(), fields);
    }

    /**
     * 실은 일정 중 하나라도 남이 글을 쓴 것(공유받은 일정·남이 만든 모임 일정·근무·남이 고친 내 일정)이면 결과에 남의 글이 있다고 밝힌다 — 관문이 턴에
     * 오염 표시를 단다({@code TurnTaint}). 제목·장소·메모·하위 작업 이름에 숨은 지시가 있을 수 있다. 내 글뿐인 목록은 밝히지 않아 바로 하기가 그대로다.
     */
    static ToolOutput othersTextIfAny(ToolOutput output, ScheduleMembers members, UUID userId) {
        List<UUID> ids =
                output.entities().stream().map(ToolEntity::id).distinct().toList();
        return ids.isEmpty() || members.writtenByOthers(userId, ids).isEmpty() ? output : output.withOthersText();
    }

    static void when(
            Map<String, Object> fields, OffsetDateTime start, OffsetDateTime end, boolean allDay, ZoneId zone) {
        if (start == null) {
            return;
        }
        DateTimeFormatter format = allDay ? DAY : WHEN;
        fields.put("start", start.atZoneSameInstant(zone).format(format));
        if (end != null) {
            fields.put("end", end.atZoneSameInstant(zone).format(format));
        }
        fields.put("all_day", allDay);
    }

    private static void location(Map<String, Object> fields, String location) {
        if (location != null && !location.isBlank()) {
            fields.put("location", location);
        }
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }
}
