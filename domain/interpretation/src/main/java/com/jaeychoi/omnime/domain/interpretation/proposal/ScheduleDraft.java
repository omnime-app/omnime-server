package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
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
        String unmatchedCategory,
        /**
         * 새 여정이 함께 말한 코스. 여정({@link DraftCategoryKind#ITINERARY})의 생성에만 차고 나머지는
         * {@link DraftCourse#none()}이다. 대화에서 고쳐 말해도({@link #correctedBy}) 그대로 옮긴다 — 날을 옮겨 기간 밖이 된 줄도
         * 버리지 않는다(앱이 "기간 밖 코스"로 보여 준다).
         */
        DraftCourse course,
        /**
         * 변경이 함께 바꾸는 설정(알림·메모·색·시간대·기념일·모임 칸 …, {@link DraftSettings}). 변경에만 차고 나머지는
         * {@link DraftSettings#none()}이다.
         */
        DraftSettings settings,
        /**
         * 사람이 음력으로 말한 날({@link DraftLunar}). 음력이 아니면 비어 있다. 생성이면 만들 일정의 음력 날(시작은 그 날의 양력), 변경이면 그
         * 음력 날로 옮겨 음력 일정으로 두라는 말이다(함께 오는 {@code date}가 그 양력 날).
         */
        DraftLunar lunar) {

    /** 음력 칸이 생기기 전의 모양. */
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
            Integer anniversarySinceYear,
            Integer timeShiftMinutes,
            String newTitle,
            String unmatchedCategory,
            DraftCourse course,
            DraftSettings settings) {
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
                timeShiftMinutes,
                newTitle,
                unmatchedCategory,
                course,
                settings,
                null);
    }

    /** 설정 칸이 생기기 전의 모양. */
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
            Integer anniversarySinceYear,
            Integer timeShiftMinutes,
            String newTitle,
            String unmatchedCategory,
            DraftCourse course) {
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
                timeShiftMinutes,
                newTitle,
                unmatchedCategory,
                course,
                DraftSettings.none());
    }

    /** 코스 칸이 생기기 전의 모양. 여정이 아닌 초안은 모두 이것으로 만든다. */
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
            Integer anniversarySinceYear,
            Integer timeShiftMinutes,
            String newTitle,
            String unmatchedCategory) {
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
                timeShiftMinutes,
                newTitle,
                unmatchedCategory,
                DraftCourse.none());
    }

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
        // 여정은 되풀이하지 않는다 — 확정 쪽도 여정 종류로 옮기면 반복을 푼다. 코스는 여정에만 있다: 다른 성격의 초안이 코스를
        // 들면 수락하는 쪽이 둘 곳이 없다.
        if (kind == DraftCategoryKind.ITINERARY) {
            recurrence = DraftRecurrence.NONE;
        }
        course = course == null || kind != DraftCategoryKind.ITINERARY ? DraftCourse.none() : course;
        settings = settings == null ? DraftSettings.none() : settings;
        lunar = lunar != null && lunar.valid() ? lunar : null;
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
                unmatchedCategory,
                course,
                settings,
                lunar);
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
                matched == null ? unmatchedName : null,
                course,
                settings,
                lunar);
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
                unmatchedCategory,
                course,
                settings,
                lunar);
    }

    /**
     * 분 이동이 <b>실제로 쓰이는지</b>. 시작 시각이나 시각을 함께 말했으면 그쪽이 이겨 분 이동은 버려진다 — 그럴 때 종일
     * 일정이라고 거절할 까닭이 없다.
     */
    public boolean shiftsByMinutes() {
        return timeShiftMinutes != null && startAt == null && timeOfDay == null;
    }

    /**
     * 이 변경이 옮길 시작 시각 — {@code baseStart}(지금의 시작)에서 날짜·시각·분 이동을 계산한다. 말해 주지 않았으면 {@code null}이고,
     * 반영하는 쪽에서 {@code null}은 "그대로 두기"라 시각이 보존된다. <b>확정 일정의 변경과 대기 중인 새 일정 초안의 고치기가 같은
     * 규칙을 쓴다</b> — 같은 "4시로"가 두 곳에서 다른 시각이 되면 안 된다.
     *
     * <p><b>{@code startAt}이 이긴다</b> — 시각까지 말한 쪽이 더 구체적이다. 지시문은 다른 칸과 함께 내지 않게 하지만 모델이 지킨다는
     * 보장은 없다.
     *
     * <p><b>날짜와 시각은 {@code zone}에서 읽는다.</b> 모델이 준 {@code date}·{@code timeOfDay}는 사용자가 말한 벽시계 값이라 그것을
     * 얹을 시간대가 있어야 뜻이 정해지는데, {@code baseStart}에 붙어 있는 오프셋은 그 시간대가 아니다 — {@code start_at}은
     * {@code timestamptz}라 순간만 저장되고 <b>읽을 때는 언제나 UTC 오프셋으로 돌아온다</b>. 그 오프셋에 벽시계를 얹으면 서울 오후
     * 5시가 17:00Z, 즉 다음 날 새벽 2시가 된다. 실제로 그렇게 옮겨진 일정이 있었다. 확정 일정은 <b>일정 자신의 시간대</b>를 준다 —
     * 여행 중에 잡은 일정을 프로필로 다시 매기면 시각이 조용히 옮겨진다.
     *
     * <p>분 이동은 시각을 못 박은 쪽({@code timeOfDay})이 이긴다. 분 이동은 벽시계가 아니라 <b>실제로 흐른 분</b>이다 — 서머타임이
     * 바뀌는 밤에 "30분 뒤로"는 30분 뒤다. {@link ZonedDateTime}의 분 더하기가 순간 위에서 센다.
     */
    public OffsetDateTime startMovedFrom(OffsetDateTime baseStart, ZoneId zone) {
        if (startAt != null) {
            return startAt;
        }
        if (baseStart == null) {
            return null;
        }
        ZonedDateTime base = baseStart.atZoneSameInstant(zone);
        ZonedDateTime moved = movedDate(base);
        if (timeOfDay != null) {
            moved = (moved == null ? base : moved).with(timeOfDay);
        } else if (timeShiftMinutes != null) {
            moved = (moved == null ? base : moved).plusMinutes(timeShiftMinutes);
        }
        return moved == null ? null : moved.toOffsetDateTime();
    }

    /**
     * 이 변경이 옮길 끝 시각. 끝을 말했으면 그것이고, 아니면 <b>길이를 지킨다</b> — "4시로 미뤄졌다"는 회의가 짧아졌다는 뜻이 아니다.
     * 옮기지 않으면 새 시작이 옛 끝을 넘어서서 끝이 시작보다 앞서고, 그러면 수락 자체가 막힌다. 시작을 옮기지 않았거나 지금의 끝이
     * 없으면 {@code null}("그대로")이다.
     *
     * <p>길이는 <b>실제로 흐른 시간</b>({@link Duration})으로 잰다. 한 시간짜리 회의는 서머타임이 끝나는 날로 옮겨져도 한 시간이다.
     * 결과를 {@code zone}으로 다시 맞추는 것은 표시용이다 — 순간은 같지만 오프셋이 시작 쪽과 어긋난 채로 남으면 읽는 사람이
     * 헷갈린다.
     *
     * @param movedStart {@link #startMovedFrom}의 답
     */
    public OffsetDateTime endMovedWith(
            OffsetDateTime baseStart, OffsetDateTime baseEnd, ZoneId zone, OffsetDateTime movedStart) {
        if (endAt != null) {
            return endAt;
        }
        if (movedStart == null || baseStart == null || baseEnd == null) {
            return null;
        }
        Duration length = Duration.between(baseStart, baseEnd);
        return movedStart.plus(length).atZoneSameInstant(zone).toOffsetDateTime();
    }

    /**
     * 이 변경 뒤에 종일인지. 말했으면 그것이고, 아니면 <b>종일 일정에 시각을 말했을 때 풀린다</b>("1시로") — 지시문이
     * {@code allDay:false}를 함께 내게 하지만 빠뜨려도 같다. 날짜만 옮기면 종일은 종일이다.
     */
    public boolean allDayAfter(boolean baseAllDay) {
        if (allDay != null) {
            return allDay;
        }
        return baseAllDay && timeOfDay == null && startAt == null;
    }

    /**
     * 종일과 시각 있는 일정 사이를 <b>건널 때</b>의 시작과 끝. 이때는 길이를 지키지 않는다 — 종일의 길이(하루)는 시각 있는
     * 일정의 길이가 아니다. 종일로 가면 그날 하루이고, 시각이 생기면 끝을 말하지 않은 한 한 시간이다(추가 지시문의 규칙과 같다).
     * 지키면 종일 하루(0시~다음 날 0시)에 "1시로"가 1시~다음 날 1시가 되어, 종일이 풀리지 않은 채 이틀짜리로 보였다(2026-09-29).
     *
     * @param start 옮긴 시작(옮기지 않았으면 지금의 시작)
     */
    public Span crossedAllDay(OffsetDateTime start, boolean allDayAfter, ZoneId zone) {
        if (allDayAfter) {
            ZonedDateTime day = start.atZoneSameInstant(zone).toLocalDate().atStartOfDay(zone);
            return new Span(day.toOffsetDateTime(), day.plusDays(1).toOffsetDateTime());
        }
        return new Span(start, endAt != null ? endAt : start.plusHours(1));
    }

    /**
     * 종일로 <b>남는</b> 변경의 시작과 끝. 종일은 그날 0시부터라 시작은 옮긴 날의 0시이고, 끝을 말하지 않았으면 길이(날 수)를 지킨다.
     * 시각은 버린다 — 종일이라고 말하면서 시각도 함께 온 변경({@code allDay:true}와 "1시")에서 시각을 두면 종일 하루가 1시~다음 날
     * 1시로 저장되어 이틀에 걸친 종일로 보인다(2026-09-29 운영과 같은 모양). 종일에 분 이동을 거절하는 까닭과 같다 — 옮길 시각이 없다.
     *
     * @param movedStart {@link #startMovedFrom}의 답
     */
    public Span keptAllDay(OffsetDateTime baseStart, OffsetDateTime baseEnd, OffsetDateTime movedStart, ZoneId zone) {
        OffsetDateTime day = movedStart
                .atZoneSameInstant(zone)
                .toLocalDate()
                .atStartOfDay(zone)
                .toOffsetDateTime();
        return new Span(day, endMovedWith(baseStart, baseEnd, zone, day));
    }

    /** 시작과 끝 한 쌍. */
    public record Span(OffsetDateTime startAt, OffsetDateTime endAt) {}

    /**
     * 시작·끝·종일 한 벌 — 변경을 얹기 전(대상의 지금 모습)이거나 얹은 뒤다. 끝은 비어 있을 수 있다(끝을 적지 않은 종일 일정).
     */
    public record Times(OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay) {

        /**
         * 끝이 시작보다 앞서는가 — 반영할 수 없는 모양이다. 시각 있는 일정은 길이 0(끝 = 시작)이 유효하지만(시각 하나를 찍어 두는
         * 쓰임), 종일은 하루도 차지하지 않는 끝(끝 ≤ 시작)이 곧 "끝이 시작보다 앞"이다.
         */
        public boolean endsBeforeStart() {
            if (endAt == null || startAt == null) {
                return false;
            }
            return allDay ? !endAt.isAfter(startAt) : endAt.isBefore(startAt);
        }
    }

    /**
     * 이 변경을 {@code base}(대상의 지금 모습)에 얹은 뒤의 시작·끝·종일. <b>반영하는 자리와 미리 보여 주는 자리가 모두 이 계산 하나를
     * 쓴다</b> — 확정 일정의 계열 변경, 이번 회차만, 대기 중인 새 일정 초안 고치기({@link #correctedBy}), 제안 카드에 보내는 "바뀐
     * 뒤". 카드가 따로 계산하던 때 보이는 것과 들어가는 것이 어긋났다(2026-09-29, 종일 하루에 "1시로").
     *
     * <ul>
     *   <li>날짜·시각은 {@link #startMovedFrom}, 끝을 말하지 않았으면 길이를 지킨다({@link #endMovedWith}). 여러 날에 걸친 시각 일정에
     *       "1시로"도 길이를 지킨다(2026-09-29 결정 3).
     *   <li>종일 일정을 풀면 길이를 지키지 않는다 — 끝을 말하지 않은 한 한 시간이다({@link #crossedAllDay}).
     *   <li><b>종일로 가면 걸친 날 전부다</b>(결정 1·4). 하루(24시간)를 넘는 시각 일정은 시작 날부터 마지막으로 걸친 날까지 — 끝이 0시
     *       정각이면 그날은 걸치지 않는다 — 이고, 하루 안의 일정(자정을 넘는 22시~1시 포함)은 시작 날 하루다. 옮겼으면 옮긴 날부터 같은
     *       날 수다.
     *   <li>종일로 남으면 시각을 버리고 그날 0시부터 날 수를 지킨다({@link #keptAllDay}).
     *   <li><b>종일로 가거나 남는데 끝을 말했으면 그 날짜까지</b>(끝 날 포함, 다음 날 0시, 결정 7) — "10월 1일까지"의 9시는 종일의 끝이
     *       아니다. 그러면 끝이 시작보다 앞설 수 있다({@link Times#endsBeforeStart}, 결정 8).
     *   <li><b>종일 일정에 0시 정각의 {@code startAt}은 날짜 이동이다</b>(결정 5) — 시각({@code timeOfDay})이 없고 종일을 풀지 않았으면,
     *       모델이 날짜를 {@code startAt}으로 낸 것이라 종일로 남고 날 수를 지킨다.
     * </ul>
     *
     * <p>종일 일정에 온 분 이동은 여기서 거르지 않는다 — 반영은 거절하고({@link #refusesMinuteShiftOn}), 초안 고치기는 뺀다. 시간대는
     * 날짜·시각을 읽을 곳이다(확정 일정은 일정 자신의 시간대).
     */
    public Times timesAfter(Times base, ZoneId zone) {
        ScheduleDraft change = base.allDay() ? midnightStartAsDate(zone) : this;
        OffsetDateTime moved = change.startMovedFrom(base.startAt(), zone);
        OffsetDateTime start = moved != null ? moved : base.startAt();
        boolean after = change.allDayAfter(base.allDay());
        if (!after) {
            if (base.allDay()) {
                Span crossed = change.crossedAllDay(start, false, zone);
                return new Times(crossed.startAt(), crossed.endAt(), false);
            }
            OffsetDateTime movedEnd = change.endMovedWith(base.startAt(), base.endAt(), zone, moved);
            return new Times(start, movedEnd != null ? movedEnd : base.endAt(), false);
        }
        if (!base.allDay()) {
            ZonedDateTime day = start.atZoneSameInstant(zone).toLocalDate().atStartOfDay(zone);
            OffsetDateTime end = change.endAt != null
                    ? dayAfter(change.endAt, zone)
                    : day.plusDays(coveredDays(base, zone)).toOffsetDateTime();
            return new Times(day.toOffsetDateTime(), end, true);
        }
        if (moved == null) {
            return change.endAt == null ? base : new Times(base.startAt(), dayAfter(change.endAt, zone), true);
        }
        Span kept = change.keptAllDay(base.startAt(), base.endAt(), moved, zone);
        OffsetDateTime end = change.endAt != null
                ? dayAfter(change.endAt, zone)
                : kept.endAt() != null ? kept.endAt() : base.endAt();
        return new Times(kept.startAt(), end, true);
    }

    /**
     * 종일 대상에 온 0시 정각의 {@code startAt}을 날짜({@code date})로 읽은 사본(결정 5). 시각을 함께 말했거나({@code timeOfDay}) 종일을
     * 푼다고 했으면({@code allDay:false}) 그대로다. {@code startAt}이 다른 칸을 이기던 것과 같게 날짜 이동·분 이동은 뺀다.
     */
    private ScheduleDraft midnightStartAsDate(ZoneId zone) {
        if (startAt == null
                || timeOfDay != null
                || Boolean.FALSE.equals(allDay)
                || !startAt.atZoneSameInstant(zone).toLocalTime().equals(LocalTime.MIDNIGHT)) {
            return this;
        }
        return new ScheduleDraft(
                title,
                null,
                startAt.atZoneSameInstant(zone).toLocalDate(),
                null,
                null,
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
                unmatchedCategory,
                course,
                settings,
                lunar);
    }

    /** 종일 일정의 새 시작으로 옮길 때 몇 날인가 — 하루(24시간)를 넘는 일정은 걸친 날 수, 그 밖에는 하루. */
    private static long coveredDays(Times base, ZoneId zone) {
        if (base.endAt() == null || !spansMoreThanADay(base.startAt(), base.endAt())) {
            return 1;
        }
        LocalDate first = base.startAt().atZoneSameInstant(zone).toLocalDate();
        ZonedDateTime end = base.endAt().atZoneSameInstant(zone);
        LocalDate last =
                end.toLocalTime().equals(LocalTime.MIDNIGHT) ? end.toLocalDate().minusDays(1) : end.toLocalDate();
        return java.time.temporal.ChronoUnit.DAYS.between(first, last) + 1;
    }

    /** 그 시각이 있는 날의 다음 날 0시 — 종일의 끝으로 읽은 "그 날짜까지". */
    private static OffsetDateTime dayAfter(OffsetDateTime at, ZoneId zone) {
        return at.atZoneSameInstant(zone)
                .toLocalDate()
                .plusDays(1)
                .atStartOfDay(zone)
                .toOffsetDateTime();
    }

    /**
     * 종일인 대상({@code baseAllDay})에 이 변경을 얹으면 거절하는가 — 분 이동만 말했고 종일을 풀지 않았다. 옮길 시각이 없다
     * ({@code ALL_DAY_TIME_SHIFT}).
     */
    public boolean refusesMinuteShiftOn(boolean baseAllDay) {
        return baseAllDay && shiftsByMinutes() && !Boolean.FALSE.equals(allDay);
    }

    /** 종일 대상에 얹으면 종일이 풀리는가 — 시각을 말했거나 종일을 푼다고 했다. 0시 정각의 {@code startAt}은 날짜라 풀지 않는다(결정 5). */
    public boolean unsetsAllDay(ZoneId zone) {
        return !midnightStartAsDate(zone).allDayAfter(true);
    }

    /** 종일을 풀라고만 했는가 — 시작·시각·분 이동·끝 어느 것도 없다(결정 6). 몇 시로 둘지 모른다. */
    public boolean unsetsAllDayWithoutATime() {
        return Boolean.FALSE.equals(allDay)
                && startAt == null
                && timeOfDay == null
                && timeShiftMinutes == null
                && endAt == null;
    }

    /** 날짜를 못 박는가 — 절대 날짜나 날짜+시각. 여러 대상·반복 회차를 모두 같은 날로 몬다. */
    public boolean fixesADate() {
        return date != null || startAt != null;
    }

    /**
     * 종일로 남기는 사본 — 시각({@code timeOfDay})·분 이동을 버리고, {@code startAt}은 그 날짜로 읽고, 종일을 푼다는 말도 버린다. 기념일에
     * 시각을 말한 변경을 반영할 때 쓴다(결정 13): 날짜를 말했으면 그 날짜로 옮기고 종일은 지킨다. 날짜는 {@code zone}에서 읽는다.
     */
    public ScheduleDraft keepingAllDay(ZoneId zone) {
        return new ScheduleDraft(
                title,
                null,
                startAt != null ? startAt.atZoneSameInstant(zone).toLocalDate() : date,
                startAt != null ? null : dateShiftDays,
                null,
                endAt,
                Boolean.FALSE.equals(allDay) ? null : allDay,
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
                unmatchedCategory,
                course,
                settings,
                lunar);
    }

    /** 반복 계열의 회차 하나에 둘 수 있는 변경(시각·이름·장소)이 있는가. 종류는 회차마다 둘 수 없다. */
    public boolean changesTimeOrText() {
        return touchesTime() || newTitle != null || location != null;
    }

    /** 시작·끝·종일 중 무엇이든 바꾸는 칸이 있는가. 없으면 대상의 시각은 그대로다(종류를 여정으로 옮겨 접히는 것은 빼고). */
    public boolean touchesTime() {
        return startAt != null
                || date != null
                || dateShiftDays != null
                || timeOfDay != null
                || timeShiftMinutes != null
                || endAt != null
                || allDay != null;
    }

    /**
     * 날짜만 옮기는 두 칸. <b>절대 날짜가 상대 이동을 이긴다</b> — 둘이 함께 오면 더 구체적인 쪽이 맞다. {@code dateShiftDays}는
     * <b>기준이 대상 자신</b>이라 여러 대상을 함께 옮겨도 서로의 간격을 지킨다. {@link ZonedDateTime}에서 세는 이유는 서머타임이다 —
     * 사용자가 말한 것은 <b>일주일 뒤 같은 시각</b>이다.
     */
    private ZonedDateTime movedDate(ZonedDateTime base) {
        if (date != null) {
            return base.with(date);
        }
        if (dateShiftDays != null) {
            return base.plusDays(dateShiftDays);
        }
        return null;
    }

    /**
     * 대기 중인 새 일정 초안(이것)을 대화에서 고쳐 말한 변경({@code change}, 변경 초안)을 얹은 <b>새 일정 초안</b>. "아니 4시로"가
     * 아직 수락하지 않은 제안을 가리키면 찾을 일정이 없다 — 초안을 고쳐 새 제안으로 내민다.
     *
     * <p>시각은 확정 일정의 변경과 <b>같은 규칙</b>이다({@link #startMovedFrom}, {@link #endMovedWith}): 날짜만 말하면 시각을, 시각만
     * 말하면 날짜를 지키고, 끝을 말하지 않으면 길이를 지킨다. 새 이름·장소는 덮는다. 다른 것은 셋이다.
     *
     * <ul>
     *   <li><b>종일과 시각 있는 일정 사이를 건너면 길이를 지키지 않는다</b> — 종일의 길이(하루)는 시각 있는 일정의 길이가 아니다.
     *       종일로 가면 그날 하루이고, 시각이 생기면 끝을 말하지 않은 한 한 시간이다(추가 지시문의 규칙과 같다). 종일 초안에 시각을
     *       말하면 종일이 풀린다 — 지시문이 {@code allDay:false}를 함께 내게 하지만 빠뜨려도 같다.
     *   <li>종일 초안에 온 분 이동은 뺀다 — 옮길 시각이 없다(확정 일정은 {@code ALL_DAY_TIME_SHIFT}로 거절한다).
     *   <li><b>종류는 얹지 않는다.</b> 변경의 종류는 사용자 종류의 이름이고 새 일정 초안의 성격이 아니다 — 새 일정의 종류는 수락하며
     *       고른다.
     * </ul>
     */
    public ScheduleDraft correctedBy(ScheduleDraft change, ZoneId zone) {
        ScheduleDraft applied = change.refusesMinuteShiftOn(isAllDay()) ? change.withoutTimeShift() : change;
        Times after = applied.timesAfter(new Times(startAt, endAt, isAllDay()), zone);
        return new ScheduleDraft(
                applied.newTitle() != null ? applied.newTitle() : title,
                after.startAt(),
                null,
                null,
                null,
                after.endAt(),
                after.allDay(),
                applied.location() != null ? applied.location() : location,
                description,
                categoryId,
                kind,
                recurrence,
                recurrenceWeekdays,
                recurrenceEndAt,
                anniversarySinceYear,
                null,
                null,
                null,
                course,
                settings,
                applied.lunar() != null ? applied.lunar() : lunar);
    }

    /** 3단계에 더한 칸(분 이동·새 제목·종류)이나 반복·설정·음력을 쓰는 변경인지. 그런 제안은 자동으로 반영하지 않는다. */
    public boolean usesNewChangeFields() {
        return timeShiftMinutes != null
                || newTitle != null
                || categoryId != null
                || recurrence != DraftRecurrence.NONE
                || !settings.isEmpty()
                || lunar != null;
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
                unmatchedCategory,
                course,
                settings,
                lunar);
    }

    /**
     * 새 여정의 코스가 그대로 넣기 애매한지({@link DraftCourse#unclearWithin}). 여정의 날은 시작 날 ~ 마지막 날이고, 끝이 자정 정각이면
     * 그 전날까지다(확정 쪽 {@code ItineraryDays}와 같은 셈). 코스가 없는 초안은 애매하지 않다. 날을 첫 날에 두기 전에 부른다.
     */
    public boolean courseUnclear(ZoneId zone) {
        if (course.isEmpty() || startAt == null) {
            return false;
        }
        LocalDate firstDay = startAt.atZoneSameInstant(zone).toLocalDate();
        LocalDate lastDay = firstDay;
        if (endAt != null) {
            ZonedDateTime end = endAt.atZoneSameInstant(zone);
            lastDay = end.toLocalTime().equals(LocalTime.MIDNIGHT)
                            && end.toLocalDate().isAfter(firstDay)
                    ? end.toLocalDate().minusDays(1)
                    : end.toLocalDate();
        }
        return course.unclearWithin(firstDay, lastDay);
    }

    /**
     * 날을 대지 않은 코스를 여정의 <b>첫 날</b>(시작 시각을 {@code zone}에서 읽은 날)에 둔 사본. 제안을 만들 때 부른다 — 카드가
     * 처음부터 어느 날의 코스인지 보여 주고, 수락이 날 없는 줄을 만나지 않는다. 시작이 없으면 그대로다(그런 초안은 제안이 되지 않는다).
     */
    public ScheduleDraft withUndatedStopsOnFirstDay(ZoneId zone) {
        if (course.isEmpty() || startAt == null) {
            return this;
        }
        DraftCourse placed = course.placedOn(startAt.atZoneSameInstant(zone).toLocalDate());
        if (placed == course) {
            return this;
        }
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
                timeShiftMinutes,
                newTitle,
                unmatchedCategory,
                placed,
                settings,
                lunar);
    }

    /**
     * 코스를 갈아 끼운 사본. 대기 중인 새 여정 제안의 코스를 대화에서 고쳐 말했을 때 쓴다("경포대는 빼줘") — 일정의 나머지 칸은
     * 그대로다.
     */
    public ScheduleDraft withCourse(DraftCourse next) {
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
                timeShiftMinutes,
                newTitle,
                unmatchedCategory,
                next,
                settings,
                lunar);
    }

    /**
     * 음력 날만 바꾼 사본({@code null}이면 양력). 대기 카드를 고쳐 날이 옮겨졌을 때 음력 날을 새 날에 맞춘 값으로 갈아 끼운다({@link
     * DraftLunar.Fit}).
     */
    public ScheduleDraft withLunar(DraftLunar next) {
        if (java.util.Objects.equals(next, lunar)) {
            return this;
        }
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
                timeShiftMinutes,
                newTitle,
                unmatchedCategory,
                course,
                settings,
                next);
    }

    /** 여정의 첫 날 — 시작 시각을 {@code zone}에서 읽은 날. 시작이 없으면 비어 있다. */
    public LocalDate firstDayIn(ZoneId zone) {
        return startAt == null ? null : startAt.atZoneSameInstant(zone).toLocalDate();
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
     *   <li>{@code ADD_STEPS}·{@code EDIT_STEPS}·{@code EDIT_COURSE} — 언제나 성립한다. 하위 작업·코스 고치기는 초안이 아니라 제안이
     *       들고 있다.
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
            case ADD_STEPS, EDIT_STEPS, EDIT_COURSE -> true;
                // 참여 답은 이미 있는 모임 일정을 가리킨다. 초안은 카드에 보일 제목·때일 뿐 만들 것이 아니다.
            case ANSWER_INVITE -> true;
        };
    }

    /**
     * 대상에 실제로 얹히는 값이 하나라도 있는지. <b>목록은 반영하는 쪽과 정확히 같아야 한다</b> —
     * 반영하지 않는 필드를 여기서 세면 "바뀐다고 말하고 아무것도 안 바뀌는" 제안이 인박스에 남는다.
     */
    private boolean changesAField() {
        return changesScheduleFields() || !settings.isEmpty();
    }

    /**
     * 일정 자체(앱의 일정 수정)에 적는 칸이 있는가. 모임 칸(성격·참여자 편집)만 바꾸는 변경은 일정을 적지 않고 모임 칸만 바꾼다.
     */
    public boolean writesSchedule() {
        return changesScheduleFields() || settings.writesSchedule();
    }

    /**
     * 그 사람의 알림만 바꾸는 변경인가({@link DraftSettings#changesOnlyReminders}). 모임 일정의 참여자는 편집 자리가 없어도 이것은 한다 —
     * 앱의 수정이 알림을 멤버 줄에 적는 것과 같다(2026-10-29 결정).
     */
    public boolean changesOnlyReminders() {
        return !changesScheduleFields()
                && (recurrenceWeekdays == null || recurrenceWeekdays.isEmpty())
                && recurrenceEndAt == null
                && unmatchedCategory == null
                && settings.changesOnlyReminders();
    }

    private boolean changesScheduleFields() {
        return startAt != null
                || date != null
                || dateShiftDays != null
                || timeOfDay != null
                || endAt != null
                || allDay != null
                || (location != null && !location.isBlank())
                || timeShiftMinutes != null
                || newTitle != null
                || categoryId != null
                || recurrence != DraftRecurrence.NONE;
    }

    private static boolean spansMoreThanADay(OffsetDateTime startAt, OffsetDateTime endAt) {
        return startAt != null
                && endAt != null
                && Duration.between(startAt, endAt).compareTo(Duration.ofDays(1)) > 0;
    }
}
