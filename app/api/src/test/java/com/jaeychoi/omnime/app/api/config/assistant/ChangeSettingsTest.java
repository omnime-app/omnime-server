package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.ScheduleKindChanges;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;

/**
 * {@code propose_update}의 설정 칸이 변경의 모양으로 옮겨지는지, 그리고 앱이 못 고치는 칸·자리는 카드 없이 까닭을 돌려주는지. AI를 부르지
 * 않는다 — 옮기는 일만 본다.
 */
class ChangeSettingsTest {

    private static final UUID ME = UUID.randomUUID();
    private static final OffsetDateTime START = OffsetDateTime.of(2026, 11, 3, 14, 30, 0, 0, ZoneOffset.ofHours(9));

    private final ObjectMapper json = new ObjectMapper();
    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final ScheduleCategory exercise =
            categories.save(ScheduleCategory.createUserCategory(ME, "운동", "#21B273", CategoryType.PLAIN, 0));
    private final ScheduleKindChanges kinds = new ScheduleKindChanges(
            (userId, name) -> name.equals("운동") ? Optional.of(exercise.id()) : Optional.empty(),
            categories,
            steps,
            scheduleId -> 0);

    private Said said() {
        return new Said();
    }

    @Test
    void writesEverySettingTheUserSaid() {
        Schedule schedule = schedule(false, List.of(10), ScheduleRecurrence.NONE);
        ObjectNode changes = json.createObjectNode();

        Optional<String> refused = write(
                said().reminders("60", "1440")
                        .notesAppend("보험증 챙기기")
                        .color("#e64545")
                        .timezone("America/New_York")
                        .clearRepeatUntil(),
                personal(schedule, "PLAIN"),
                changes);

        assertThat(refused).isEmpty();
        ObjectNode settings = (ObjectNode) changes.get("settings");
        assertThat(settings.get("reminders").toString()).isEqualTo("[60,1440]");
        assertThat(settings.get("notesAppend").asText()).isEqualTo("보험증 챙기기");
        assertThat(settings.get("color").asText()).isEqualTo("#E64545");
        assertThat(settings.get("timezone").asText()).isEqualTo("America/New_York");
        assertThat(settings.get("clearRepeatUntil").asBoolean()).isTrue();
    }

    /** "하나 더"는 지금 목록에 더한 뒤의 목록이다 — 카드가 보여 준 것이 들어간다. */
    @Test
    void addsToTheCurrentReminders() {
        ObjectNode changes = json.createObjectNode();

        write(
                said().remindersAdd("60"),
                personal(schedule(false, List.of(10), ScheduleRecurrence.NONE), "PLAIN"),
                changes);

        assertThat(changes.at("/settings/reminders").toString()).isEqualTo("[10,60]");
    }

    @Test
    void turningRemindersOffIsAnEmptyList() {
        ObjectNode changes = json.createObjectNode();

        write(
                said().remindersOff(),
                personal(schedule(false, List.of(10, 60), ScheduleRecurrence.NONE), "PLAIN"),
                changes);

        assertThat(changes.at("/settings/reminders").toString()).isEqualTo("[]");
    }

    @Test
    void onlyThePickersValuesAreTaken() {
        Schedule timed = schedule(false, List.of(), ScheduleRecurrence.NONE);
        Schedule allDay = schedule(true, List.of(), ScheduleRecurrence.NONE);

        assertThatThrownBy(() -> write(said().reminders("15"), personal(timed, "PLAIN"), json.createObjectNode()))
                .isInstanceOf(ToolRejectedException.class);
        assertThatThrownBy(() -> write(said().reminders("60"), personal(allDay, "PLAIN"), json.createObjectNode()))
                .as("종일 일정은 그날 시각으로 고른다")
                .isInstanceOf(ToolRejectedException.class);
        ObjectNode morning = json.createObjectNode();
        write(said().reminders("-540"), personal(allDay, "PLAIN"), morning);
        assertThat(morning.at("/settings/reminders").toString()).isEqualTo("[-540]");
    }

    @Test
    void refusesWrongShapes() {
        Schedule schedule = schedule(false, List.of(), ScheduleRecurrence.NONE);

        assertThatThrownBy(() -> write(said().color("red"), personal(schedule, "PLAIN"), json.createObjectNode()))
                .isInstanceOf(ToolRejectedException.class);
        assertThatThrownBy(() -> write(said().timezone("Seoul"), personal(schedule, "PLAIN"), json.createObjectNode()))
                .isInstanceOf(ToolRejectedException.class);
        assertThatThrownBy(() -> write(said().kind("WORK"), personal(schedule, "PLAIN"), json.createObjectNode()))
                .isInstanceOf(ToolRejectedException.class);
    }

    @Test
    void aViewOnlyScheduleGetsNoCard() {
        ChangeSettings.Target viewer = new ChangeSettings.Target(
                ME, schedule(false, List.of(), ScheduleRecurrence.NONE), false, false, false, "PLAIN");

        assertThat(write(said().remindersOff(), viewer, json.createObjectNode()))
                .contains(ChangeSettings.READ_ONLY);
    }

    /** 함께 편집하는 사람은 내용은 고치지만 종류·성격은 소유자의 것이다. */
    @Test
    void onlyTheOwnerChangesTheKindOrCategory() {
        ChangeSettings.Target editor = new ChangeSettings.Target(
                ME, schedule(false, List.of(), ScheduleRecurrence.NONE), false, true, false, "PLAIN");

        assertThat(write(said().kind("TODO"), editor, json.createObjectNode())).contains(ChangeSettings.OWNER_ONLY);
        assertThat(write(said().clearCategory(), editor, json.createObjectNode()))
                .contains(ChangeSettings.OWNER_ONLY);
        assertThat(write(said().notesAppend("준비물"), editor, json.createObjectNode()))
                .isEmpty();
    }

    @Test
    void groupSchedulesHaveNoCategoryOrOwnColor() {
        ChangeSettings.Target team = groupSchedule(true, "PLAIN");

        assertThat(write(said().color("#E64545"), team, json.createObjectNode()))
                .contains(ChangeSettings.NOT_FOR_GROUP_SCHEDULE);
        assertThat(write(said().category("운동"), team, json.createObjectNode()))
                .contains(ChangeSettings.NOT_FOR_GROUP_SCHEDULE);
    }

    @Test
    void groupSettingsAreForTheCreatorOnly() {
        assertThat(write(said().participantsCanEdit("true"), groupSchedule(false, "PLAIN"), json.createObjectNode()))
                .contains(ChangeSettings.OWNER_ONLY);
        assertThat(write(
                        said().participantsCanEdit("true"),
                        personal(schedule(false, List.of(), ScheduleRecurrence.NONE), "PLAIN"),
                        json.createObjectNode()))
                .contains(ChangeSettings.GROUP_SCHEDULE_ONLY);
        ObjectNode changes = json.createObjectNode();
        assertThat(write(said().participantsCanEdit("true"), groupSchedule(true, "PLAIN"), changes))
                .isEmpty();
        assertThat(changes.at("/settings/participantsCanEdit").asBoolean()).isTrue();
    }

    @Test
    void aGroupAnniversaryKeepsItsKind() {
        assertThat(write(said().kind("PLAIN"), groupSchedule(true, "ANNIVERSARY"), json.createObjectNode()))
                .contains(ChangeSettings.KIND_CHANGE_NOT_ALLOWED);
        assertThat(write(said().kind("ANNIVERSARY"), groupSchedule(true, "TODO"), json.createObjectNode()))
                .contains(ChangeSettings.KIND_CHANGE_NOT_ALLOWED);
    }

    /** 모임 일정의 성격은 모임 칸이고, 할 일에서 나가면 하위 작업이 사라진다고 알린다. */
    @Test
    void aGroupKindChangeWarnsWhatGoes() {
        ChangeSettings.Target team = groupSchedule(true, "TODO");
        steps.replace(team.schedule().id(), List.of(new ScheduleStep(UUID.randomUUID(), "물 챙기기", 0, null)));
        ObjectNode changes = json.createObjectNode();

        write(said().kind("plain"), team, changes);

        assertThat(changes.at("/settings/teamKind").asText()).isEqualTo("PLAIN");
        assertThat(changes.at("/settings/drops").toString()).contains("STEPS");
        assertThat(changes.has("category")).isFalse();
    }

    /** 개인 일정의 성격은 종류라, 성격 이름을 변경의 종류 칸에 싣는다. 하위 작업이 없으면 사라진다고 말하지 않는다. */
    @Test
    void aPersonalKindChangeMovesToThatKindsCategory() {
        ObjectNode changes = json.createObjectNode();

        write(said().kind("ITINERARY"), personal(schedule(false, List.of(), ScheduleRecurrence.NONE), "TODO"), changes);

        assertThat(changes.get("category").asText()).isEqualTo("ITINERARY");
        assertThat(changes.at("/settings/drops").toString())
                .doesNotContain("STEPS")
                .contains("CHECK");
    }

    /** 이름으로 고른 종류의 성격이 다르면 그것도 알린다. */
    @Test
    void aNamedCategoryOfAnotherKindWarnsToo() {
        Schedule todo = schedule(false, List.of(), ScheduleRecurrence.NONE);
        steps.replace(todo.id(), List.of(new ScheduleStep(UUID.randomUUID(), "서류", 0, null)));
        ObjectNode changes = json.createObjectNode();

        write(said().category("운동"), personal(todo, "TODO"), changes);

        assertThat(changes.at("/settings/drops").toString()).contains("STEPS");
    }

    @Test
    void anniversaryFieldsNeedAnAnniversary() {
        assertThat(write(
                        said().sinceYear(2019),
                        personal(schedule(false, List.of(), ScheduleRecurrence.NONE), "PLAIN"),
                        json.createObjectNode()))
                .contains(ChangeSettings.ANNIVERSARY_ONLY);
        ObjectNode yearly = json.createObjectNode();
        assertThat(write(
                        said().sinceYear(2019),
                        personal(schedule(true, List.of(), ScheduleRecurrence.YEARLY), "ANNIVERSARY"),
                        yearly))
                .isEmpty();
        assertThat(yearly.at("/settings/anniversarySinceYear").asInt()).isEqualTo(2019);
        ObjectNode days = json.createObjectNode();
        assertThat(write(
                        said().milestones("100", "1000"),
                        personal(schedule(true, List.of(), ScheduleRecurrence.NONE), "ANNIVERSARY"),
                        days))
                .isEmpty();
        assertThat(days.at("/settings/milestoneDays").toString()).isEqualTo("[100,1000]");
    }

    private Optional<String> write(Said said, ChangeSettings.Target target, ObjectNode changes) {
        return ChangeSettings.write(said.build(), target, kinds, changes).refused();
    }

    private static ChangeSettings.Target personal(Schedule schedule, String kind) {
        return new ChangeSettings.Target(ME, schedule, true, true, false, kind);
    }

    private static ChangeSettings.Target groupSchedule(boolean creator, String kind) {
        return new ChangeSettings.Target(
                ME, schedule(false, List.of(), ScheduleRecurrence.NONE), creator, true, true, kind);
    }

    private static Schedule schedule(boolean allDay, List<Integer> reminders, ScheduleRecurrence recurrence) {
        OffsetDateTime start = allDay ? START.withHour(0).withMinute(0) : START;
        return Schedule.create(
                ME,
                new NewSchedule(
                        "치과",
                        null,
                        start,
                        allDay ? start.plusDays(1) : start.plusHours(1),
                        allDay,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        reminders,
                        recurrence,
                        null));
    }

    /** 말한 칸을 하나씩 채우는 도우미. */
    private static final class Said {
        private List<String> reminders = List.of();
        private List<String> remindersAdd = List.of();
        private boolean remindersOff;
        private String notesAppend;
        private String color;
        private String timezone;
        private boolean clearCategory;
        private boolean clearRepeatUntil;
        private Long sinceYear;
        private List<String> milestones = List.of();
        private String kind;
        private String participantsCanEdit;
        private String category;

        Said reminders(String... values) {
            reminders = List.of(values);
            return this;
        }

        Said remindersAdd(String... values) {
            remindersAdd = List.of(values);
            return this;
        }

        Said remindersOff() {
            remindersOff = true;
            return this;
        }

        Said notesAppend(String text) {
            notesAppend = text;
            return this;
        }

        Said color(String value) {
            color = value;
            return this;
        }

        Said timezone(String value) {
            timezone = value;
            return this;
        }

        Said clearCategory() {
            clearCategory = true;
            return this;
        }

        Said clearRepeatUntil() {
            clearRepeatUntil = true;
            return this;
        }

        Said sinceYear(long year) {
            sinceYear = year;
            return this;
        }

        Said milestones(String... days) {
            milestones = List.of(days);
            return this;
        }

        Said kind(String value) {
            kind = value;
            return this;
        }

        Said participantsCanEdit(String value) {
            participantsCanEdit = value;
            return this;
        }

        Said category(String value) {
            category = value;
            return this;
        }

        ChangeSettings.Said build() {
            return new ChangeSettings.Said(
                    reminders,
                    remindersAdd,
                    remindersOff,
                    Optional.ofNullable(notesAppend),
                    Optional.empty(),
                    Optional.ofNullable(color),
                    Optional.ofNullable(timezone),
                    clearCategory,
                    clearRepeatUntil,
                    Optional.ofNullable(sinceYear),
                    milestones,
                    Optional.ofNullable(kind),
                    Optional.ofNullable(participantsCanEdit),
                    Optional.ofNullable(category),
                    false,
                    Optional.empty());
        }
    }
}
