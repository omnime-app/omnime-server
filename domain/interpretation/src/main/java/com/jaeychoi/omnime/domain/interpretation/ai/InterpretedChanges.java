package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftLunar;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftSettings;

/**
 * 변경이 <b>바꾸려는 값</b>. 바뀐 뒤의 사실만 담는다.
 *
 * <p><b>빈 칸은 "모른다"가 아니라 "안 바뀐다"는 뜻이다.</b> 모델은 사용자의 달력을 보지 못하므로 기존
 * 값을 알 길이 없고, 알 필요도 없다 — 그 값을 아는 것은 대상 일정 자신이다. 그래서 여기 없는 필드는
 * 반영할 때 그대로 남는다.
 *
 * <p><b>시간을 바꾸는 축이 넷인 이유는 사용자가 아는 것이 네 가지이기 때문이다.</b> 하나로 뭉치면
 * 그중 셋이 죽는다.
 *
 * <ul>
 *   <li>{@code startAt} — 날짜와 시각을 둘 다 말했다("내일 3시로")
 *   <li>{@code date} — 날짜만 말했다("9월 13일로"). 시각은 대상의 것을 지킨다
 *   <li>{@code dateShiftDays} — 날짜를 상대로 말했다("10일 뒤로", "하루 당겨"는 −1).
 *       <b>대상마다 제 날짜에 더하므로 여러 건을 함께 옮길 때 유일하게 맞는 칸이다</b> —
 *       {@code date}는 전부를 같은 날짜로 몰아 버린다
 *   <li>{@code timeOfDay} — 시각만 말했다("3시로"). 날짜는 대상의 것을 지킨다.
 *       이 칸이 없으면 "발표 준비 3시로 옮겨줘"가 통째로 버려진다 — 대상의 날짜를 모르니
 *       {@code startAt}을 만들 수 없기 때문이다
 * </ul>
 *
 * <p>배타 관계는 둘이다. {@code startAt}은 가장 구체적이라 나머지 셋을 이기고,
 * {@code date}와 {@code dateShiftDays}는 서로를 밀어낸다. {@code timeOfDay}는 날짜 칸과 <b>함께 올 수
 * 있다</b> — "내일로 옮기고 3시로"가 한 마디다.
 *
 * <p><b>분 단위 이동({@code timeShiftMinutes})은 다섯째 축이다</b>(3단계 3-3). "30분 뒤로"는 날짜도 시각도 말하지 않고
 * 대상의 지금 시각에 더하라는 말이라, 넷 중 어느 칸에도 담기지 않았다 — 모델이 기존 시각을 지어내거나 그 건을
 * 버렸다. 음수는 앞당김이고 날짜 이동과 함께 올 수 있다. <b>{@code timeOfDay}와 함께 오면 {@code timeOfDay}가
 * 이긴다</b> — 시각을 못 박은 쪽이 더 구체적이다.
 *
 * <p><b>새 제목은 {@code newTitle}에 따로 받는다.</b> {@code ScheduleDraft}의 {@code title}은 변경·취소에서 "대상을
 * 가리키는 이름"({@code reference.query})이라, 새 제목을 같은 칸에 담으면 갈라 놓은 두 축이 한 칸에서 다시 만나
 * 찾는 말이 제목을 덮는다. 지시문이 "이름으로 가리키는 말은 query, 바꿀 새 이름은 newTitle"로 가른다.
 *
 * <p>{@code category}는 종류의 <b>이름</b>이다. 모델은 사용자의 종류 목록을 보지 못하므로 id가 아니라 사용자가 말한
 * 이름을 받고, 서버가 목록에서 맞춘다. 셋 다 새 칸이라 모양이 어긋나면 그 칸만 버린다({@link LenientFields}).
 *
 * <p><b>반복은 새 주기로 바꾸자는 말만 받는다</b>(5-2, 분석의 "목표를 반복으로" · "매년 반복"). {@code recurrence}가 비었거나
 * 모르는 값이면 반복은 그대로다 — 반복을 없애는 변경은 받지 않는다. 요일은 매주일 때만, 끝나는 날은 주기와 함께일 때만 뜻이 있다.
 */
public record InterpretedChanges(
        OffsetDateTime startAt,
        LocalDate date,
        Integer dateShiftDays,
        LocalTime timeOfDay,
        OffsetDateTime endAt,
        String location,
        Boolean allDay,
        @JsonDeserialize(using = LenientFields.Minutes.class) Integer timeShiftMinutes,
        @JsonDeserialize(using = LenientFields.Text.class) String newTitle,
        @JsonDeserialize(using = LenientFields.Text.class) String category,
        @JsonDeserialize(using = LenientFields.Text.class) String recurrence,
        List<Integer> recurrenceWeekdays,
        OffsetDateTime recurrenceEndAt,
        /** 함께 바꾸는 설정(알림·메모·색·모임 칸 …). 에이전트의 바꾸기 도구만 채운다. 비어 있으면 설정은 그대로다. */
        DraftSettings settings,
        /**
         * 음력으로 말한 새 날("음력 9월 21일로") — 그 음력 날로 옮겨 음력 일정으로 둔다. {@code date}가 함께 와 그 날의 양력이다. 에이전트의
         * 바꾸기 도구만 채운다.
         */
        DraftLunar lunar) {

    /** 음력 칸이 생기기 전의 모양. */
    public InterpretedChanges(
            OffsetDateTime startAt,
            LocalDate date,
            Integer dateShiftDays,
            LocalTime timeOfDay,
            OffsetDateTime endAt,
            String location,
            Boolean allDay,
            Integer timeShiftMinutes,
            String newTitle,
            String category,
            String recurrence,
            List<Integer> recurrenceWeekdays,
            OffsetDateTime recurrenceEndAt,
            DraftSettings settings) {
        this(
                startAt,
                date,
                dateShiftDays,
                timeOfDay,
                endAt,
                location,
                allDay,
                timeShiftMinutes,
                newTitle,
                category,
                recurrence,
                recurrenceWeekdays,
                recurrenceEndAt,
                settings,
                null);
    }

    /** 설정 칸이 생기기 전의 모양. */
    public InterpretedChanges(
            OffsetDateTime startAt,
            LocalDate date,
            Integer dateShiftDays,
            LocalTime timeOfDay,
            OffsetDateTime endAt,
            String location,
            Boolean allDay,
            Integer timeShiftMinutes,
            String newTitle,
            String category,
            String recurrence,
            List<Integer> recurrenceWeekdays,
            OffsetDateTime recurrenceEndAt) {
        this(
                startAt,
                date,
                dateShiftDays,
                timeOfDay,
                endAt,
                location,
                allDay,
                timeShiftMinutes,
                newTitle,
                category,
                recurrence,
                recurrenceWeekdays,
                recurrenceEndAt,
                null,
                null);
    }

    /** 반복 칸이 생기기 전의 모양. */
    public InterpretedChanges(
            OffsetDateTime startAt,
            LocalDate date,
            Integer dateShiftDays,
            LocalTime timeOfDay,
            OffsetDateTime endAt,
            String location,
            Boolean allDay,
            Integer timeShiftMinutes,
            String newTitle,
            String category) {
        this(
                startAt,
                date,
                dateShiftDays,
                timeOfDay,
                endAt,
                location,
                allDay,
                timeShiftMinutes,
                newTitle,
                category,
                null,
                null,
                null);
    }

    /** 분 이동·새 제목·종류 칸이 생기기 전의 모양. */
    public InterpretedChanges(
            OffsetDateTime startAt,
            LocalDate date,
            Integer dateShiftDays,
            LocalTime timeOfDay,
            OffsetDateTime endAt,
            String location,
            Boolean allDay) {
        this(startAt, date, dateShiftDays, timeOfDay, endAt, location, allDay, null, null, null, null, null, null);
    }

    /** 바꿀 것이 하나라도 있는지. 아무것도 안 바뀌는 변경은 제안이 될 수 없다. */
    public boolean changesAnything() {
        return startAt != null
                || date != null
                || dateShiftDays != null
                || timeOfDay != null
                || endAt != null
                || (location != null && !location.isBlank())
                || allDay != null
                || timeShiftMinutes != null
                || (newTitle != null && !newTitle.isBlank())
                || (category != null && !category.isBlank())
                || changesRecurrence()
                || (settings != null && !settings.isEmpty());
    }

    /** 새 주기를 말했는가. 반복 없음({@code NONE})과 모르는 값은 말하지 않은 것이다. */
    public boolean changesRecurrence() {
        return DraftRecurrence.of(recurrence) != DraftRecurrence.NONE;
    }

    /**
     * 새 칸(분 이동·새 제목·종류·반복·설정)을 모두 뺀 사본. 그 칸을 그릴 줄 모르는 옛 앱에서 온 요청에 쓴다 — 옛 앱은 이 셋을 모르고
     * "바뀌는 것 없음" 카드를 그린다. 남는 것이 없으면 {@link #changesAnything()}이 거짓이 되어 그 건은 제안이 되지 않는다.
     * 이름은 처음 제목·종류만 가릴 때 붙인 것이다(요청 표시 {@code acceptsRenames}와 짝이라 그대로 둔다).
     */
    InterpretedChanges withoutRenames() {
        return new InterpretedChanges(
                startAt,
                date,
                dateShiftDays,
                timeOfDay,
                endAt,
                location,
                allDay,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    }
}
