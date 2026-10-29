package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.ScheduleKindChanges;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * {@code propose_update}의 설정 칸(알림·메모·색·시간대·카테고리 빼기·반복 끝 지우기·기념일·성격·참여자 편집)을 변경의 모양
 * ({@code changes.settings})으로 옮긴다(2026-10-28 기획 "말로 일정 설정 바꾸기"). <b>AI는 앱보다 더 하지 못한다</b> — 앱 편집 화면이
 * 못 고치는 칸·자리면 카드를 만들지 않고 까닭(코드)을 돌려준다. 모양이 틀린 값은 모델이 고칠 일이라 거절한다.
 *
 * <ul>
 *   <li>알림은 앱 고르개의 값만 받는다(시각 일정 0·10·30·60·1440, 종일 일정 그날 7·9·12·18·21시와 전날 21시). "하나 더"는 지금 목록에
 *       더한 뒤의 목록을 싣는다 — 카드가 보여 준 것이 들어가는 것이다. 함께하는 사람의 알림은 그 사람의 것이다
 *   <li>카테고리·성격은 소유자만(함께하는 사람의 종류는 그 사람의 분류일 뿐이다). 모임 일정은 종류·색이 없고 성격과 참여자 편집은 만든
 *       사람만, 기념일과 다른 성격 사이는 오가지 못한다(앱과 같다)
 *   <li>개인 일정의 성격 바꾸기는 그 성격의 종류로 옮기는 것이다 — 변경의 종류 칸에 성격 이름을 싣는다(서버가 종류 맞추기 규칙으로 고른다)
 *   <li>성격이 바뀌면 사라지는 것({@code drops})을 센다 — 카드의 빨간 줄
 * </ul>
 */
final class ChangeSettings {

    /** 시각 일정의 알림 고르개(앱 {@code EventReminder.presets}). */
    static final Set<Integer> TIMED_REMINDERS = Set.of(0, 10, 30, 60, 1440);
    /** 종일 일정의 알림 고르개 — 그날 7·9·12·18·21시(자정 뒤라 음수)와 전날 21시(앱 {@code EventReminder.allDayPresets}). */
    static final Set<Integer> ALL_DAY_REMINDERS = Set.of(-420, -540, -720, -1080, -1260, 180);

    private static final Pattern HEX = Pattern.compile("#[0-9A-Fa-f]{6}");
    private static final Set<String> KINDS = Set.of("PLAIN", "TODO", "CHALLENGE", "ANNIVERSARY", "ITINERARY");

    /** 카드를 만들지 않는 까닭 — 모델이 사람에게 말한다. */
    static final String READ_ONLY = "READ_ONLY";

    static final String OWNER_ONLY = "OWNER_ONLY";
    static final String NOT_FOR_GROUP_SCHEDULE = "NOT_FOR_GROUP_SCHEDULE";
    static final String GROUP_SCHEDULE_ONLY = "GROUP_SCHEDULE_ONLY";
    static final String KIND_CHANGE_NOT_ALLOWED = "KIND_CHANGE_NOT_ALLOWED";
    static final String ANNIVERSARY_ONLY = "ANNIVERSARY_ONLY";

    private ChangeSettings() {}

    /**
     * 모델이 말한 설정 칸. 빈 칸은 말하지 않은 것이다.
     *
     * @param allDay 같은 카드가 종일을 바꾸면 그 값(알림 고르개를 가른다)
     */
    record Said(
            List<String> reminders,
            List<String> remindersAdd,
            boolean remindersOff,
            Optional<String> notesAppend,
            Optional<String> notesReplace,
            Optional<String> color,
            Optional<String> timezone,
            boolean clearCategory,
            boolean clearRepeatUntil,
            Optional<Long> anniversarySinceYear,
            List<String> milestoneDays,
            Optional<String> kind,
            Optional<String> participantsCanEdit,
            Optional<String> category,
            boolean repeatUntil,
            Optional<Boolean> allDay) {

        boolean saysAnything() {
            return !reminders.isEmpty()
                    || !remindersAdd.isEmpty()
                    || remindersOff
                    || notesAppend.isPresent()
                    || notesReplace.isPresent()
                    || color.isPresent()
                    || timezone.isPresent()
                    || clearCategory
                    || clearRepeatUntil
                    || anniversarySinceYear.isPresent()
                    || !milestoneDays.isEmpty()
                    || kind.isPresent()
                    || participantsCanEdit.isPresent();
        }

        /** 알림을 말했는가. */
        boolean saysReminders() {
            return !reminders.isEmpty() || !remindersAdd.isEmpty() || remindersOff;
        }

        /**
         * 알림만 말했는가 — 다른 설정·종류·카테고리는 없다. 설정 밖의 칸(시각·제목 …)은 부르는 쪽이 따로 본다. 모임 일정의 참여자는 편집
         * 자리가 없어도 자기 알림은 바꾼다(2026-10-29 결정).
         */
        boolean changesOnlyReminders() {
            return saysReminders()
                    && notesAppend.isEmpty()
                    && notesReplace.isEmpty()
                    && color.isEmpty()
                    && timezone.isEmpty()
                    && !clearCategory
                    && !clearRepeatUntil
                    && anniversarySinceYear.isEmpty()
                    && milestoneDays.isEmpty()
                    && kind.isEmpty()
                    && participantsCanEdit.isEmpty()
                    && category.isEmpty()
                    && !repeatUntil;
        }

        /** 성격·종류를 바꾸는가 — 사라지는 것을 셀 때다. */
        boolean changesKind() {
            return kind.isPresent() || category.isPresent();
        }
    }

    /**
     * 고를 일정을 이 사람이 보는 모습.
     *
     * @param schedule 이 사람이 보는 일정(알림은 이 사람의 것)
     * @param writable 내용을 고칠 수 있는가(소유자여도 끝난 모임의 일정은 아니다)
     * @param kind 일정의 성격(모임 일정은 모임 유형, 개인은 소유자 종류의 성격)
     */
    record Target(UUID userId, Schedule schedule, boolean owner, boolean writable, boolean team, String kind) {}

    /** 옮긴 결과 — 거절이면 {@code refused}가 차고, 아니면 {@code changes}에 실었다. */
    record Outcome(Optional<String> refused) {
        static final Outcome WRITTEN = new Outcome(Optional.empty());

        static Outcome refusing(String reason) {
            return new Outcome(Optional.of(reason));
        }
    }

    /**
     * 설정 칸을 {@code changes}에 싣는다 — 설정은 {@code changes.settings}, 개인 일정의 성격은 {@code changes.category}다.
     *
     * @throws ToolRejectedException 값의 모양이 틀렸다(모델이 고쳐 다시 부른다)
     */
    static Outcome write(Said said, Target target, ScheduleKindChanges kinds, ObjectNode changes) {
        requireShapes(said);
        if (!target.writable()) {
            return Outcome.refusing(READ_ONLY);
        }
        boolean categoryWords = said.clearCategory() || said.category().isPresent();
        if (target.team() && (categoryWords || said.color().isPresent())) {
            return Outcome.refusing(NOT_FOR_GROUP_SCHEDULE);
        }
        if (!target.team() && said.participantsCanEdit().isPresent()) {
            return Outcome.refusing(GROUP_SCHEDULE_ONLY);
        }
        if (!target.owner()
                && (categoryWords
                        || said.kind().isPresent()
                        || said.participantsCanEdit().isPresent())) {
            return Outcome.refusing(OWNER_ONLY);
        }
        Optional<String> kind = said.kind().map(value -> value.strip().toUpperCase(Locale.ROOT));
        if (target.team()
                && kind.isPresent()
                && !kind.get().equals(target.kind())
                && (kind.get().equals("ANNIVERSARY") || "ANNIVERSARY".equals(target.kind()))) {
            return Outcome.refusing(KIND_CHANGE_NOT_ALLOWED);
        }
        String kindAfter = kind.orElse(target.kind());
        ScheduleRecurrence recurrence = target.schedule().recurrence();
        if (said.anniversarySinceYear().isPresent()
                && !("ANNIVERSARY".equals(kindAfter) && recurrence == ScheduleRecurrence.YEARLY)) {
            return Outcome.refusing(ANNIVERSARY_ONLY);
        }
        if (!said.milestoneDays().isEmpty()
                && !("ANNIVERSARY".equals(kindAfter) && recurrence == ScheduleRecurrence.NONE)) {
            return Outcome.refusing(ANNIVERSARY_ONLY);
        }
        if (!said.saysAnything() && !said.changesKind()) {
            return Outcome.WRITTEN;
        }
        ObjectNode settings = changes.putObject("settings");
        remindersOf(said, target).ifPresent(list -> {
            ArrayNode array = settings.putArray("reminders");
            list.forEach(array::add);
        });
        said.notesAppend().ifPresent(text -> settings.put("notesAppend", text));
        said.notesReplace().ifPresent(text -> settings.put("notesReplace", text));
        said.color().ifPresent(color -> settings.put("color", color.strip().toUpperCase(Locale.ROOT)));
        said.timezone().ifPresent(zone -> settings.put("timezone", zone.strip()));
        if (said.clearCategory()) {
            settings.put("clearCategory", true);
        }
        if (said.clearRepeatUntil()) {
            settings.put("clearRepeatUntil", true);
        }
        said.anniversarySinceYear().ifPresent(year -> settings.put("anniversarySinceYear", year.intValue()));
        if (!said.milestoneDays().isEmpty()) {
            ArrayNode array = settings.putArray("milestoneDays");
            numbers(said.milestoneDays(), "milestone_days").forEach(array::add);
        }
        said.participantsCanEdit()
                .ifPresent(value -> settings.put("participantsCanEdit", Boolean.parseBoolean(value.strip())));
        String droppedTo = null;
        if (kind.isPresent()) {
            if (target.team()) {
                settings.put("teamKind", kind.get());
            } else {
                // 개인 일정의 성격은 종류다 — 그 성격의 종류로 옮긴다(종류 맞추기가 성격 이름도 받는다).
                changes.put("category", kind.get());
            }
            droppedTo = kind.get();
        } else if (said.category().isPresent() && !target.team()) {
            droppedTo = kinds.personalKindNamed(target.userId(), said.category().get())
                    .orElse(null);
        }
        if (droppedTo != null) {
            List<String> drops = kinds.dropsOf(target.schedule(), target.kind(), droppedTo);
            if (!drops.isEmpty()) {
                ArrayNode array = settings.putArray("drops");
                drops.forEach(array::add);
            }
        }
        if (settings.isEmpty()) {
            changes.remove("settings");
        }
        return Outcome.WRITTEN;
    }

    /** 바꾼 뒤의 알림 목록. 말하지 않았으면 비어 있다. */
    private static Optional<List<Integer>> remindersOf(Said said, Target target) {
        if (said.remindersOff()) {
            return Optional.of(List.of());
        }
        if (said.reminders().isEmpty() && said.remindersAdd().isEmpty()) {
            return Optional.empty();
        }
        boolean allDay = said.allDay().orElse(target.schedule().allDay());
        Set<Integer> allowed = allDay ? ALL_DAY_REMINDERS : TIMED_REMINDERS;
        TreeSet<Integer> after = new TreeSet<>();
        if (said.reminders().isEmpty()) {
            after.addAll(target.schedule().reminderMinutesBeforeList());
        }
        List<Integer> added = new ArrayList<>(numbers(said.reminders(), "reminders"));
        added.addAll(numbers(said.remindersAdd(), "reminders_add"));
        for (Integer minutes : added) {
            if (!allowed.contains(minutes)) {
                throw ToolRejectedException.invalidInput((allDay ? "an all-day schedule" : "a timed schedule")
                        + " takes reminders only from " + new TreeSet<>(allowed));
            }
        }
        after.addAll(added);
        return Optional.of(List.copyOf(after));
    }

    private static void requireShapes(Said said) {
        if (said.remindersOff()
                && (!said.reminders().isEmpty() || !said.remindersAdd().isEmpty())) {
            throw ToolRejectedException.invalidInput("reminders_off goes alone");
        }
        if (!said.reminders().isEmpty() && !said.remindersAdd().isEmpty()) {
            throw ToolRejectedException.invalidInput("give reminders or reminders_add, not both");
        }
        said.color().ifPresent(color -> {
            if (!HEX.matcher(color.strip()).matches()) {
                throw ToolRejectedException.invalidInput("color must look like #E53935");
            }
        });
        said.timezone().ifPresent(zone -> {
            try {
                ZoneId.of(zone.strip());
            } catch (DateTimeException wrong) {
                throw ToolRejectedException.invalidInput("timezone must be an IANA name like America/New_York");
            }
        });
        if (said.clearCategory() && said.category().isPresent()) {
            throw ToolRejectedException.invalidInput("give new_category or clear_category, not both");
        }
        if (said.kind().isPresent() && said.category().isPresent()) {
            throw ToolRejectedException.invalidInput("give new_kind or new_category, not both");
        }
        if (said.clearRepeatUntil() && said.repeatUntil()) {
            throw ToolRejectedException.invalidInput("give repeat_until or clear_repeat_until, not both");
        }
        said.kind().ifPresent(kind -> {
            if (!KINDS.contains(kind.strip().toUpperCase(Locale.ROOT))) {
                throw ToolRejectedException.invalidInput(
                        "new_kind must be PLAIN, TODO, CHALLENGE, ANNIVERSARY or ITINERARY");
            }
        });
        said.participantsCanEdit().ifPresent(value -> {
            String flag = value.strip().toLowerCase(Locale.ROOT);
            if (!flag.equals("true") && !flag.equals("false")) {
                throw ToolRejectedException.invalidInput("participants_can_edit must be true or false");
            }
        });
        said.anniversarySinceYear().ifPresent(year -> {
            if (year < 1900 || year > 2999) {
                throw ToolRejectedException.invalidInput("anniversary_since_year must be a year like 2019");
            }
        });
    }

    private static List<Integer> numbers(List<String> values, String field) {
        List<Integer> numbers = new ArrayList<>();
        for (String value : values) {
            try {
                numbers.add(Integer.parseInt(value.strip()));
            } catch (NumberFormatException wrong) {
                throw ToolRejectedException.invalidInput(field + " must be whole numbers");
            }
        }
        return numbers;
    }
}
