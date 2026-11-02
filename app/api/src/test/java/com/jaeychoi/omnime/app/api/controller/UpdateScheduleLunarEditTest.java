package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.UpdateScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarCalendarKind;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarCalendarUnsupportedException;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarEdit;
import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;

/**
 * 일정 수정 본문의 {@code lunar}가 무엇을 하나. 앱의 편집 폼은 모든 칸을 싣는다 — 날을 보낸 수정에 음력이 없으면 양력으로 고른 것이다. 날이 없는
 * 수정(알림만)과 캘린더 동기화는 음력을 모르므로 그대로 둔다.
 */
class UpdateScheduleLunarEditTest {

    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void lunarValueSetsIt() throws Exception {
        LunarEdit edit = read("{\"startAt\":\"2026-10-30T09:00:00+09:00\","
                        + "\"lunar\":{\"calendar\":\"KOREAN\",\"month\":9,\"day\":20,\"leap\":false}}")
                .lunarEdit();

        assertThat(edit).isEqualTo(LunarEdit.set(new ScheduleLunar(LunarCalendarKind.KOREAN, 9, 20, false)));
    }

    @Test
    void nullOrMissingLunarWithAStartMakesItSolar() throws Exception {
        assertThat(read("{\"startAt\":\"2026-10-30T09:00:00+09:00\",\"lunar\":null}")
                        .lunarEdit())
                .isEqualTo(LunarEdit.CLEAR);
        assertThat(read("{\"startAt\":\"2026-10-30T09:00:00+09:00\"}").lunarEdit())
                .isEqualTo(LunarEdit.CLEAR);
    }

    @Test
    void editWithoutAStartOrFromCalendarSyncKeepsIt() throws Exception {
        assertThat(read("{\"title\":\"생신\"}").lunarEdit()).isEqualTo(LunarEdit.KEEP);
        assertThat(read("{\"startAt\":\"2026-10-30T09:00:00+09:00\",\"fromCalendarSync\":true}")
                        .lunarEdit())
                .isEqualTo(LunarEdit.KEEP);
    }

    @Test
    void unknownCalendarIsRejected() {
        assertThatThrownBy(() -> read("{\"lunar\":{\"calendar\":\"CHINESE\",\"month\":9,\"day\":20,\"leap\":false}}")
                        .lunarEdit())
                .isInstanceOf(LunarCalendarUnsupportedException.class);
    }

    private UpdateScheduleRequest read(String body) throws Exception {
        return json.readValue(body, UpdateScheduleRequest.class);
    }
}
