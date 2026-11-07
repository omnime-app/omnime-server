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
 *
 * <p><b>근무표가 만든 근무는 이름과 시각만 싣는다</b>({@link #withoutFreeText}) — 장소·메모는 근무표를 짠 사람이 쓴 자유 글이라 모델에게 보내지 않는다.
 * 그래서 근무가 섞인 목록도 턴을 오염시키지 않는다(2026-10-31 사용자). 앱의 달력·상세는 그대로 보인다.
 */
final class ScheduleFields {
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm (E)", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd (E)", Locale.ENGLISH);

    private ScheduleFields() {}

    static ToolEntity of(ScheduleOccurrence occurrence, ZoneId zone) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", nullToEmpty(occurrence.title()));
        when(fields, occurrence.startAt(), occurrence.endAt(), occurrence.allDay(), zone);
        if (!withoutFreeText(occurrence.schedule())) {
            location(fields, occurrence.location());
        }
        fields.put("repeats", occurrence.schedule().recurrence() != ScheduleRecurrence.NONE);
        personalShift(fields, occurrence.schedule());
        lunar(fields, occurrence.schedule());
        return new ToolEntity(AssistantKinds.SCHEDULE, occurrence.schedule().id(), fields);
    }

    static ToolEntity of(Schedule schedule, ZoneId zone) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", nullToEmpty(schedule.title()));
        when(fields, schedule.startAt(), schedule.endAt(), schedule.allDay(), zone);
        if (!withoutFreeText(schedule)) {
            location(fields, schedule.location());
        }
        fields.put("repeats", schedule.recurrence() != ScheduleRecurrence.NONE);
        personalShift(fields, schedule);
        lunar(fields, schedule);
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
     * 실은 일정 중 하나라도 남이 글을 쓴 것(공유받은 일정·남이 만든 모임 일정·남이 고친 내 일정)이면 결과에 남의 글이 있다고 밝힌다 — 관문이 턴에
     * 오염 표시를 단다({@code TurnTaint}). 제목·장소·메모·하위 작업 이름에 숨은 지시가 있을 수 있다. 내 글뿐인 목록은 밝히지 않아 바로 하기가 그대로다.
     */
    static ToolOutput othersTextIfAny(ToolOutput output, ScheduleMembers members, UUID userId) {
        List<UUID> ids =
                output.entities().stream().map(ToolEntity::id).distinct().toList();
        return ids.isEmpty() || members.writtenByOthers(userId, ids).isEmpty() ? output : output.withOthersText();
    }

    /** 모델에게 자유 글(장소·메모)을 싣지 않는 일정인가 — 근무표가 만든 근무다. 이름(근무·포지션)과 시각은 싣는다. */
    static boolean withoutFreeText(Schedule schedule) {
        return schedule.isRosterShift();
    }

    /**
     * 개인 근무면 넣을 때 복사한 근무 시간대 "데이(D)"를 싣는다 — 제목은 종류 이름("근무")뿐이라 이것이 없으면 D와 N을 가르지 못한다(2026-11-01,
     * 근무 에이전트가 개인 근무를 본다). 내가 지은 이름이라 남의 글이 아니다.
     */
    private static void personalShift(Map<String, Object> fields, Schedule schedule) {
        if (schedule.personalShift() != null) {
            String name = schedule.personalShift().name();
            String code = schedule.personalShift().code();
            fields.put("shift", name == null || name.isBlank() ? code : name + "(" + code + ")");
        }
    }

    /**
     * 음력 일정이면 "음력 9월 21일"(윤달이면 "음력 윤4월 3일")을 싣는다 — 제목에는 음력 표시가 없어(앱 화면만 "(음력)"을 붙인다) "일요일 음력 일정
     * 지워 줘"에 모델이 제목에서 '음력'을 찾다가 못 찾았다(2026-11-07 실사용). 내가 고른 날이라 남의 글이 아니다.
     */
    private static void lunar(Map<String, Object> fields, Schedule schedule) {
        if (schedule.lunar() != null) {
            fields.put(
                    "lunar",
                    "음력 " + (schedule.lunar().leap() ? "윤" : "")
                            + schedule.lunar().month() + "월 " + schedule.lunar().day() + "일");
        }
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
