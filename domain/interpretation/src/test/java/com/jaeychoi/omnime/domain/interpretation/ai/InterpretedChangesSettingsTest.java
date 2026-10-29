package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;

/** 바꾸기 도구가 싣는 설정 칸({@code changes.settings})이 변경 초안까지 가는지 — 설정만 바꾸는 변경도 제안이 된다. */
class InterpretedChangesSettingsTest {

    private final ObjectMapper json = new ObjectMapper()
            .findAndRegisterModules()
            .disable(DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE);

    private InterpretedSchedule read(String changes) throws Exception {
        return json.readValue(
                "{\"action\":\"UPDATE\",\"confidence\":0.9,\"reference\":{\"query\":\"치과\"},\"changes\":" + changes
                        + "}",
                InterpretedSchedule.class);
    }

    @Test
    void settingsAloneAreAChange() throws Exception {
        InterpretedSchedule event = read("{\"settings\":{\"reminders\":[30,1440],\"notesAppend\":\"보험증\","
                + "\"color\":\"#E64545\",\"clearRepeatUntil\":true,\"teamKind\":\"TODO\",\"participantsCanEdit\":true,"
                + "\"drops\":[\"STEPS\"]}}");

        assertThat(event.changes().changesAnything()).isTrue();
        ScheduleDraft draft = event.toDraft();
        assertThat(draft.describesSchedule(ProposalType.UPDATE)).isTrue();
        assertThat(draft.usesNewChangeFields()).as("설정은 언제나 묻는다").isTrue();
        assertThat(draft.settings().reminders()).containsExactly(30, 1440);
        assertThat(draft.settings().notesAppend()).isEqualTo("보험증");
        assertThat(draft.settings().color()).isEqualTo("#E64545");
        assertThat(draft.settings().clearRepeatUntil()).isTrue();
        assertThat(draft.settings().teamKind()).isEqualTo(DraftCategoryKind.TODO);
        assertThat(draft.settings().participantsCanEdit()).isTrue();
        assertThat(draft.settings().drops()).containsExactly("STEPS");
        assertThat(draft.writesSchedule()).isTrue();
    }

    @Test
    void anEmptyReminderListTurnsRemindersOff() throws Exception {
        ScheduleDraft draft = read("{\"settings\":{\"reminders\":[]}}").toDraft();

        assertThat(draft.settings().reminders()).isEmpty();
        assertThat(draft.describesSchedule(ProposalType.UPDATE)).isTrue();
    }

    /** 모임 칸만 바꾸는 변경은 일정을 적지 않는다 — 앱의 모임 칸 바꾸기만 탄다. */
    @Test
    void groupOnlySettingsDoNotWriteTheSchedule() throws Exception {
        ScheduleDraft draft =
                read("{\"settings\":{\"participantsCanEdit\":false}}").toDraft();

        assertThat(draft.describesSchedule(ProposalType.UPDATE)).isTrue();
        assertThat(draft.writesSchedule()).isFalse();
    }

    /** 알림만 바꾸는 변경 — 참여자 편집이 꺼진 모임 일정의 참여자도 하는 일이다. 다른 칸이 하나라도 섞이면 아니다. */
    @Test
    void onlyARemindersChangeCountsAsOwnReminders() throws Exception {
        assertThat(read("{\"settings\":{\"reminders\":[30]}}").toDraft().changesOnlyReminders())
                .isTrue();
        assertThat(read("{\"settings\":{\"reminders\":[]}}").toDraft().changesOnlyReminders())
                .as("알림 끄기도 알림이다")
                .isTrue();
        assertThat(read("{\"timeOfDay\":\"09:00\",\"settings\":{\"reminders\":[30]}}")
                        .toDraft()
                        .changesOnlyReminders())
                .isFalse();
        assertThat(read("{\"settings\":{\"reminders\":[30],\"notesAppend\":\"물\"}}")
                        .toDraft()
                        .changesOnlyReminders())
                .isFalse();
        assertThat(read("{\"settings\":{\"notesAppend\":\"물\"}}").toDraft().changesOnlyReminders())
                .isFalse();
    }

    @Test
    void oldAppsGetNoSettings() throws Exception {
        InterpretedSchedule event =
                read("{\"settings\":{\"color\":\"#E64545\"}}").withoutRenames();

        assertThat(event.changes().changesAnything()).isFalse();
    }

    @Test
    void warningsAloneChangeNothing() throws Exception {
        assertThat(read("{\"settings\":{\"drops\":[\"STEPS\"]}}").changes().changesAnything())
                .isFalse();
    }
}
