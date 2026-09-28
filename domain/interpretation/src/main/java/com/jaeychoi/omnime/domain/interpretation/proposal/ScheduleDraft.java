package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * AI가 해석한 일정 초안. 확정 일정({@code Schedule})과는 별도 타입이다.
 *
 * <p>모르는 값은 지어내지 않고 {@code null}로 둔다. {@code categoryId}는 AI가 사용자의 카테고리 목록을
 * 모르므로 항상 비어 있고, 사용자가 수락하면서 고른다. AI가 말하는 것은 {@code kind} —
 * <b>카테고리가 아니라 성격</b>이고, 그 성격을 사용자의 카테고리로 옮기는 일은 목록을 들고 있는 쪽이 한다.
 *
 * <p><b>이 타입은 조치마다 다른 것을 담는다.</b> 생성이면 만들 일정 자체이고, 변경이면 <b>바꿀 값만</b>
 * 담는다 — 그때 비어 있는 칸은 "모른다"가 아니라 "안 바뀐다"는 뜻이다. 모델은 사용자의 달력을 보지
 * 못하므로 기존 값을 알 길이 없고, 그 값을 아는 것은 반영 시점에 읽는 대상 일정 자신이다.
 *
 * <p><b>{@code title}도 조치마다 다르다.</b> 생성이면 새 일정의 이름이고, 변경·취소면 <b>대상을 가리키던
 * 이름</b>이라 새 제목으로 쓰지 않는다. 변경·취소에서는 비어 있을 수도 있다 — "내일 일정 전부 미뤄줘"는
 * 어느 이름도 대지 않는다.
 *
 * <p><b>날짜·시각을 바꾸는 칸이 넷인 이유</b>는 사용자가 아는 것이 네 가지이기 때문이다.
 * {@code startAt}(날짜+시각) · {@code date}(절대 날짜) · {@code dateShiftDays}(상대 이동) ·
 * {@code timeOfDay}(시각만). 하나로 뭉치면 나머지 셋이 죽는다 — 예전에 칸이 {@code startAt} 하나였을
 * 때 "9월 13일로 옮겨"와 "3시로 옮겨"가 통째로 버려졌다. 다섯째는 {@code timeShiftMinutes}(분 단위 이동, 음수는
 * 앞당김)다 — "30분 뒤로"는 대상의 지금 시각에 더하라는 말이라 넷 중 어디에도 담기지 않는다. {@code timeOfDay}와
 * 함께 오면 {@code timeOfDay}가 이긴다.
 *
 * <p><b>변경에서 {@code newTitle}은 새 이름, {@code categoryId}는 옮겨 갈 종류다</b>(3-3). {@code title}이 가리키던
 * 이름이라 새 이름은 따로 둔다. {@code categoryId}는 생성에서는 언제나 비어 있고(수락하며 사용자가 고른다), 변경에서는
 * 모델이 말한 종류 이름을 서버가 사용자 목록에서 맞춘 결과다. 못 맞췄으면 비어 있고 그 이름이
 * {@code unmatchedCategory}에 남는다 — 카드가 "‘{이름}’ 종류를 찾지 못했어요"라고 알린다.
 */
public record ScheduleDraft(
        String title,
        OffsetDateTime startAt,
        LocalDate date,
        Integer dateShiftDays,
        LocalTime timeOfDay,
        OffsetDateTime endAt,
        Boolean allDay,
        String location,
        String description,
        UUID categoryId,
        DraftCategoryKind kind,
        DraftRecurrence recurrence,
        List<Integer> recurrenceWeekdays,
        OffsetDateTime recurrenceEndAt,
        Integer anniversarySinceYear,
        Integer timeShiftMinutes,
        String newTitle,
        String unmatchedCategory) {

    /** 분 이동·새 제목·종류 바꾸기 칸이 생기기 전의 모양. 생성은 모두 이것으로 만든다. */
    public ScheduleDraft(
            String title,
            OffsetDateTime startAt,
            LocalDate date,
            Integer dateShiftDays,
            LocalTime timeOfDay,
            OffsetDateTime endAt,
            Boolean allDay,
            String location,
            String description,
            UUID categoryId,
            DraftCategoryKind kind,
            DraftRecurrence recurrence,
            List<Integer> recurrenceWeekdays,
            OffsetDateTime recurrenceEndAt,
            Integer anniversarySinceYear) {
        this(
                title,
                startAt,
                date,
                dateShiftDays,
                timeOfDay,
                endAt,
                allDay,
                location,
                description,
                categoryId,
                kind,
                recurrence,
                recurrenceWeekdays,
                recurrenceEndAt,
                anniversarySinceYear,
                null,
                null,
                null);
    }

    public ScheduleDraft {
        timeShiftMinutes = timeShiftMinutes != null && timeShiftMinutes == 0 ? null : timeShiftMinutes;
        newTitle = newTitle == null || newTitle.isBlank() ? null : newTitle.strip();
        unmatchedCategory = unmatchedCategory == null || unmatchedCategory.isBlank() ? null : unmatchedCategory.strip();
        kind = kind == null ? DraftCategoryKind.PLAIN : kind;
        recurrence = recurrence == null ? DraftRecurrence.NONE : recurrence;
        // 기념일은 해마다 오는 것이라 주기가 곧 성격이다. 모델이 성격만 맞히고 주기를 빠뜨리는 일이
        // 잦아, 말이 갈릴 때는 **성격을 믿는다** — 낱말("생일")에서 읽은 것이 주기 값보다 굳다.
        if (kind == DraftCategoryKind.ANNIVERSARY) {
            recurrence = DraftRecurrence.YEARLY;
        }
        // 반복하면서 하루를 넘겨 이어지는 일정은 둘 중 하나를 잘못 읽은 것이다. 지시문이 가르는 두
        // 모양 — 반복("매주 화요일")과 기간("9/5~9/6 워크샵") — 을 한 건이 동시에 가질 수 없다.
        // WEEKLY인데 종료가 사흘 뒤면 회차가 서로 겹쳐 달력에 계속 켜져 있는 막대로 그려진다.
        //
        // 버리는 쪽은 반복이다. 시작·종료 시각은 입력에 적혀 있어 사용자가 눈으로 확인할 수 있는
        // 사실이고, 반복은 낱말 하나에서 유추한 수식어다. 확인할 수 있는 쪽을 남긴다.
        //
        // 경계는 하루다. 종일 일정이 정확히 24시간짜리로 오는 일이 흔해서 그것까지 반복을 뺏으면
        // 멀쩡한 "매일 종일" 일정이 망가진다.
        if (recurrence != DraftRecurrence.NONE && spansMoreThanADay(startAt, endAt)) {
            recurrence = DraftRecurrence.NONE;
        }
        // 반복하지 않는 일정의 종료일과, 첫 회차보다 앞선 종료일은 버린다. 확정 일정은 후자를
        // 예외로 거부하므로(InvalidRecurrenceEndAtException) 그대로 두면 모델이 잘못 읽은 날짜
        // 하나가 수락 자체를 막는다. 초안 단계에서는 못 쓰는 값을 버리는 편이 낫다.
        if (recurrence == DraftRecurrence.NONE
                || (recurrenceEndAt != null && startAt != null && recurrenceEndAt.isBefore(startAt))) {
            recurrenceEndAt = null;
        }
        // 주기가 요일 목록을 받는 것은 WEEKLY뿐이다. 다른 주기에 붙은 목록은 확정 일정이 어차피
        // 버리므로(Schedule이 같은 규칙을 둔다) 초안에서도 남기지 않는다 — 두 곳이 다르게 보관하면
        // 수락 전후로 화면이 달라진다.
        recurrenceWeekdays = recurrence == DraftRecurrence.WEEKLY ? normalizeWeekdays(recurrenceWeekdays) : List.of();
        // 처음 해는 해마다 오는 것에만 있다. 그리고 앞으로 올 수는 없다 — "2030년부터"는 모델이
        // 지어낸 값이거나 사용자가 잘못 적은 것이고, 어느 쪽이든 남은 햇수를 음수로 세게 만든다.
        anniversarySinceYear =
                recurrence == DraftRecurrence.YEARLY ? sinceYearOrNull(anniversarySinceYear, startAt) : null;
    }

    /** 1=월..7=일. 범위를 벗어난 수는 버리고, 겹친 것은 하나로 하고, 차례를 맞춘다. */
    private static List<Integer> normalizeWeekdays(List<Integer> weekdays) {
        if (weekdays == null) {
            return List.of();
        }
        return weekdays.stream()
                .filter(day -> day != null && day >= 1 && day <= 7)
                .distinct()
                .sorted()
                .toList();
    }

    private static Integer sinceYearOrNull(Integer sinceYear, OffsetDateTime startAt) {
        if (sinceYear == null || startAt == null) {
            return null;
        }
        return sinceYear <= startAt.getYear() ? sinceYear : null;
    }

    /**
     * 아무것도 말하지 않는 초안. {@link ProposalType#ADD_STEPS}가 쓴다 — 그 제안이 채우는 것은 하위
     * 작업이고 일정 자체는 건드리지 않으므로, 여기 담을 값이 없다.
     */
    /**
     * 메모 끝에 줄을 덧붙인 사본. 하위 작업을 담을 곳이 없거나 한도를 넘을 때 <b>버리지 않고</b> 메모로 보낸다 —
     * 성격을 작업에서 딴 데로 바꿀 때 하위 작업을 메모로 옮기는 것과 같은 모양이다.
     */
    public ScheduleDraft withNoteLines(String heading, List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return this;
        }
        StringBuilder note = new StringBuilder();
        if (description != null && !description.isBlank()) {
            note.append(description.strip()).append("\n\n");
        }
        note.append(heading);
        lines.forEach(line -> note.append("\n☐ ").append(line));
        return new ScheduleDraft(
                title,
                startAt,
                date,
                dateShiftDays,
                timeOfDay,
                endAt,
                allDay,
                location,
                note.toString(),
                categoryId,
                kind,
                recurrence,
                recurrenceWeekdays,
                recurrenceEndAt,
                anniversarySinceYear,
                timeShiftMinutes,
                newTitle,
                unmatchedCategory);
    }

    /**
     * 종류 이름을 맞춘 사본. 맞췄으면 {@code categoryId}가 차고, 못 맞췄으면 비운 채 그 이름을
     * {@code unmatchedCategory}에 남긴다 — 그 항목만 빼고 나머지를 제안한다.
     */
    public ScheduleDraft withCategory(UUID matched, String unmatchedName) {
        return new ScheduleDraft(
                title,
                startAt,
                date,
                dateShiftDays,
                timeOfDay,
                endAt,
                allDay,
                location,
                description,
                matched,
                kind,
                recurrence,
                recurrenceWeekdays,
                recurrenceEndAt,
                anniversarySinceYear,
                timeShiftMinutes,
                newTitle,
                matched == null ? unmatchedName : null);
    }

    /**
     * 분 이동을 뺀 사본. 가리킨 일정이 전부 종일이면 옮길 시각이 없어 그 칸만 버린다 — 반영하는 쪽은 종일 일정에 온 분
     * 이동을 거절한다({@code ALL_DAY_TIME_SHIFT}).
     */
    public ScheduleDraft withoutTimeShift() {
        return new ScheduleDraft(
                title,
                startAt,
                date,
                dateShiftDays,
                timeOfDay,
                endAt,
                allDay,
                location,
                description,
                categoryId,
                kind,
                recurrence,
                recurrenceWeekdays,
                recurrenceEndAt,
                anniversarySinceYear,
                null,
                newTitle,
                unmatchedCategory);
    }

    /**
     * 분 이동이 <b>실제로 쓰이는지</b>. 시작 시각이나 시각을 함께 말했으면 그쪽이 이겨 분 이동은 버려진다 — 그럴 때 종일
     * 일정이라고 거절할 까닭이 없다.
     */
    public boolean shiftsByMinutes() {
        return timeShiftMinutes != null && startAt == null && timeOfDay == null;
    }

    /** 3단계에 더한 칸(분 이동·새 제목·종류)을 쓰는 변경인지. 그런 제안은 자동으로 반영하지 않는다. */
    public boolean usesNewChangeFields() {
        return timeShiftMinutes != null || newTitle != null || categoryId != null;
    }

    /**
     * 되풀이하는 새 일정의 첫 회차를 {@code reference} 이후로 옮긴 사본. 모델은 "매주 월수 아침 7시"를
     * 오늘(월) 오전 10시에 받아도 첫 회차를 <b>이미 지난 오늘 7시</b>로 적는다 — 지시문에 "지금 이후 첫 회차"를
     * 적어도 지키지 않았고(2026-09-28 시험, 모든 모델), 시간표 사진에서도 같았다. 요일과 시각이 있으니 계산으로
     * 정확히 옮길 수 있는 일이라 모델에게 맡기지 않는다.
     *
     * <p><b>날짜만 준 것은 날짜로 잰다.</b> 종일이거나 00:00에 시작하면 "오늘부터 매일"의 오늘은 지난 것이
     * 아니다 — 시각으로 재면 오늘 0시가 지났다며 내일로 밀린다(시험 중 실제로 그랬다).
     *
     * <p>매일·매주만 옮긴다. 매달·매해는 날짜가 곧 뜻이라("매달 25일", "생일") 옮기면 다른 날이 된다.
     */
    public ScheduleDraft startingNoEarlierThan(OffsetDateTime reference) {
        if (startAt == null || (recurrence != DraftRecurrence.DAILY && recurrence != DraftRecurrence.WEEKLY)) {
            return this;
        }
        OffsetDateTime now = reference.withOffsetSameInstant(startAt.getOffset());
        boolean dateOnly = isAllDay() || startAt.toLocalTime().equals(LocalTime.MIDNIGHT);
        OffsetDateTime first = startAt;
        for (int day = 0; day <= 7 && (isBefore(first, now, dateOnly) || !fallsOnRepeatDay(first, startAt)); day++) {
            first = first.plusDays(1);
        }
        if (first.equals(startAt)) {
            return this;
        }
        Duration shift = Duration.between(startAt, first);
        return withTimes(first, endAt == null ? null : endAt.plus(shift));
    }

    /**
     * 종일 일정의 끝이 시작보다 늦지 않으면 끝을 이튿날 0시로 둔 사본. 종일의 끝은 "그다음 날 0시"(반열린 구간)인데
     * 모델이 끝을 시작과 같게 적어 0일짜리 일정이 되는 일이 있었다(2026-09-28 시험, 여정 "토요일 강릉").
     */
    public ScheduleDraft endingAfterStartWhenAllDay() {
        if (!isAllDay() || startAt == null || endAt == null || endAt.isAfter(startAt)) {
            return this;
        }
        return withTimes(startAt, startAt.plusDays(1));
    }

    private static boolean isBefore(OffsetDateTime at, OffsetDateTime now, boolean dateOnly) {
        return dateOnly ? at.toLocalDate().isBefore(now.toLocalDate()) : at.isBefore(now);
    }

    /** 요일을 말하지 않은 매주는 처음 받은 시작 요일이 곧 반복 요일이다. */
    private boolean fallsOnRepeatDay(OffsetDateTime at, OffsetDateTime given) {
        if (recurrence != DraftRecurrence.WEEKLY) {
            return true;
        }
        return recurrenceWeekdays.isEmpty()
                ? at.getDayOfWeek() == given.getDayOfWeek()
                : recurrenceWeekdays.contains(at.getDayOfWeek().getValue());
    }

    private ScheduleDraft withTimes(OffsetDateTime newStartAt, OffsetDateTime newEndAt) {
        return new ScheduleDraft(
                title,
                newStartAt,
                date,
                dateShiftDays,
                timeOfDay,
                newEndAt,
                allDay,
                location,
                description,
                categoryId,
                kind,
                recurrence,
                recurrenceWeekdays,
                recurrenceEndAt,
                anniversarySinceYear,
                timeShiftMinutes,
                newTitle,
                unmatchedCategory);
    }

    public static ScheduleDraft empty() {
        return new ScheduleDraft(
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    /** 생성 경로에서만 쓴다. 확정 일정의 {@code allDay}는 값이 반드시 있어야 하기 때문이다. */
    public boolean isAllDay() {
        return Boolean.TRUE.equals(allDay);
    }

    /**
     * 이 초안이 제안이 될 수 있는지. 판정을 이 타입에 두는 이유는 모델이 여러 건을 돌려주면 그중
     * 일부만 조건을 못 채울 수 있어서다 — 그때 필요한 것은 해석 전체를 실패시키는 예외가 아니라 못
     * 쓰는 것 하나를 걸러 내는 술어다.
     *
     * <p><b>기준은 조치마다 다르다.</b> 하나로 재면 날짜만 말한 변경과 취소가 전부 버려진다.
     *
     * <ul>
     *   <li>{@code CREATE} — 제목과 시작 시각. 만들 일정의 시작을 모르면 만들 수 없다.
     *   <li>{@code UPDATE} — <b>바꿀 것 하나.</b> 제목은 요구하지 않는다 — 대상을 가리키는 일은
     *       {@code ScheduleReference}가 하고, "내일 일정 전부 미뤄줘"에는 댈 이름이 없다.
     *   <li>{@code ADD_STEPS}·{@code EDIT_STEPS} — 언제나 성립한다. 하위 작업은 초안이 아니라 제안이 들고 있다.
     *   <li>{@code CANCEL} — 언제나 성립한다. 지우는 조치라 바꿀 값이 있을 자리 자체가 없고,
     *       대상을 가리킬 수 있는지는 {@code ScheduleReference}가 이미 판정했다.
     * </ul>
     */
    public boolean describesSchedule(ProposalType type) {
        return switch (type == null ? ProposalType.CREATE : type) {
            case CREATE -> title != null && !title.isBlank() && startAt != null;
            case UPDATE -> changesAField();
            case CANCEL -> true;
                // 하위 작업은 초안이 아니라 제안이 든다. 여기서 볼 것이 없고, 볼 것이 없다는 사실이
                // 곧 성립이다 — 나눌 것이 있는지는 제안 자신이 판정한다.
            case ADD_STEPS, EDIT_STEPS -> true;
        };
    }

    /**
     * 대상에 실제로 얹히는 값이 하나라도 있는지. <b>목록은 반영하는 쪽과 정확히 같아야 한다</b> —
     * 반영하지 않는 필드를 여기서 세면 "바뀐다고 말하고 아무것도 안 바뀌는" 제안이 인박스에 남는다.
     */
    private boolean changesAField() {
        return startAt != null
                || date != null
                || dateShiftDays != null
                || timeOfDay != null
                || endAt != null
                || allDay != null
                || (location != null && !location.isBlank())
                || timeShiftMinutes != null
                || newTitle != null
                || categoryId != null;
    }

    private static boolean spansMoreThanADay(OffsetDateTime startAt, OffsetDateTime endAt) {
        return startAt != null
                && endAt != null
                && Duration.between(startAt, endAt).compareTo(Duration.ofDays(1)) > 0;
    }
}
