package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.List;

/**
 * 변경이 함께 바꾸는 일정 설정 — 앱 편집 화면에서 고치는 칸 중 시각·이름·장소·종류·반복 밖의 것(2026-10-28 기획 "말로 일정 설정
 * 바꾸기"). <b>빈 칸은 "그대로"다.</b> 모두 회차마다 다를 수 없는 칸이라 반복 일정의 "이번 회차만"이어도 계열에 얹는다.
 *
 * <p>제안 도구(에이전트)만 채운다. 모델은 값을 말하고, 지금 값에 기대는 셈(알림 하나 더)은 도구가 제안할 때 해 둔다 — 카드가 보여 준
 * 목록이 들어가는 목록이다. 메모 붙이기만 반영할 때 지금 메모 뒤에 붙인다(그사이 고친 메모를 덮지 않게).
 *
 * @param reminders 바꾼 뒤의 알림 목록(시작 몇 분 전, 음수는 종일 일정의 그날 시각). 비면 알림을 끈다
 * @param notesAppend 메모(일정 설명) 끝에 붙일 글
 * @param notesReplace 메모를 갈아 끼울 글. 빈 글은 받지 않는다 — 메모 지우기는 앱에서 한다
 * @param color 일정 색({@code #RRGGBB})
 * @param timezone 일정의 시간대(IANA 이름)
 * @param clearCategory 카테고리를 뺀다
 * @param clearRepeatUntil 반복이 끝나는 날을 지운다(계속 반복)
 * @param anniversarySinceYear 기념일이 처음 있었던 해
 * @param milestoneDays 기념일의 며칠째 알림(100, 1000 …). 비면 끈다
 * @param teamKind 모임 일정의 새 성격. 개인 일정의 성격은 종류(카테고리)라 {@code ScheduleDraft#categoryId}로 바꾼다
 * @param participantsCanEdit 모임 일정의 참여자도 고칠 수 있는가 — 만든 사람만 바꾼다
 * @param drops 성격이 바뀌며 보이지 않게 되는 것(확정 쪽 {@code CategoryTypeLoss}의 이름) — 카드의 빨간 줄이다. 제안할 때 센다
 */
public record DraftSettings(
        List<Integer> reminders,
        String notesAppend,
        String notesReplace,
        String color,
        String timezone,
        boolean clearCategory,
        boolean clearRepeatUntil,
        Integer anniversarySinceYear,
        List<Integer> milestoneDays,
        DraftCategoryKind teamKind,
        Boolean participantsCanEdit,
        List<String> drops) {

    private static final DraftSettings NONE =
            new DraftSettings(null, null, null, null, null, false, false, null, null, null, null, List.of());

    public DraftSettings {
        reminders = reminders == null ? null : List.copyOf(reminders);
        notesAppend = blankAsNull(notesAppend);
        notesReplace = blankAsNull(notesReplace);
        color = blankAsNull(color);
        timezone = blankAsNull(timezone);
        milestoneDays = milestoneDays == null ? null : List.copyOf(milestoneDays);
        drops = drops == null ? List.of() : List.copyOf(drops);
    }

    public static DraftSettings none() {
        return NONE;
    }

    /** 바꾸는 것이 하나도 없는가. 경고({@code drops})는 바꾸는 것이 아니다. */
    public boolean isEmpty() {
        return !writesSchedule() && teamKind == null && participantsCanEdit == null;
    }

    /** 일정 자체(앱의 일정 수정)에 적는 칸이 있는가. 모임 칸(성격·참여자 편집)은 따로 적는다. */
    public boolean writesSchedule() {
        return reminders != null
                || notesAppend != null
                || notesReplace != null
                || color != null
                || timezone != null
                || clearCategory
                || clearRepeatUntil
                || anniversarySinceYear != null
                || milestoneDays != null;
    }

    /**
     * 알림만 바꾸는가. 알림은 그 사람의 것이라 모임 일정의 참여자는 "참여자도 수정할 수 있어요"가 꺼져 있어도 바꾼다 — 앱의 수정과 같다
     * (2026-10-29 결정).
     */
    public boolean changesOnlyReminders() {
        return reminders != null
                && notesAppend == null
                && notesReplace == null
                && color == null
                && timezone == null
                && !clearCategory
                && !clearRepeatUntil
                && anniversarySinceYear == null
                && milestoneDays == null
                && teamKind == null
                && participantsCanEdit == null;
    }

    /** 메모를 바꾸는가. */
    public boolean changesNotes() {
        return notesAppend != null || notesReplace != null;
    }

    /** 지금 메모({@code current})에 얹은 뒤의 메모. 갈아 끼운 뒤 붙인다. 메모를 바꾸지 않으면 {@code null}("그대로")이다. */
    public String notesAfter(String current) {
        if (!changesNotes()) {
            return null;
        }
        String base = notesReplace != null ? notesReplace : current;
        if (notesAppend == null) {
            return base;
        }
        return base == null || base.isBlank() ? notesAppend : base.stripTrailing() + "\n" + notesAppend;
    }

    private static String blankAsNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
