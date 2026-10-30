package com.jaeychoi.omnime.domain.roster;

import java.util.List;

import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;

/**
 * 근무표의 장소·메모·미리 알림 — 게시하면 근무 일정 하나하나에 실린다(장소 → 일정 장소, 메모 → 일정 메모, 미리 알림 → 근무하는 사람의 알림).
 * 장소·메모는 사용자가 쓴 글이라 저장할 때 잠근다.
 *
 * @param location 비면 장소 없음. {@link #MAX_LOCATION_LENGTH}자까지
 * @param notes 비면 메모 없음. 길이는 모임장의 일정 메모 한도(요금제)와 같다 — {@link #validated}가 잰다
 * @param reminderMinutesBefore 미리 알림(분). 일정 미리 알림과 같은 범위 — 시작 1년 전부터 시작 하루 뒤(음수)까지, 겹치면 하나로
 */
public record RosterDetails(String location, String notes, List<Integer> reminderMinutesBefore) {

    public static final int MAX_LOCATION_LENGTH = 100;

    /** 일정 미리 알림의 범위({@code Schedule#normalizeReminders})와 같다 — 근무 일정에 그대로 실리므로 다르면 게시가 실패한다. */
    static final int MAX_REMINDER_MINUTES_BEFORE = 365 * 24 * 60;

    static final int MAX_REMINDER_MINUTES_AFTER = 24 * 60;

    public RosterDetails {
        location = blankToNull(location);
        notes = blankToNull(notes);
        reminderMinutesBefore = List.copyOf(reminderMinutesBefore == null ? List.of() : reminderMinutesBefore);
    }

    public static RosterDetails none() {
        return new RosterDetails(null, null, List.of());
    }

    /**
     * 들어온 값을 검사한다.
     *
     * @param maxNotesLength 모임장의 일정 메모 한도
     * @throws InvalidRosterException 장소·메모가 길거나 미리 알림이 범위 밖이다
     */
    public static RosterDetails validated(
            String location, String notes, List<Integer> reminderMinutesBefore, int maxNotesLength) {
        RosterDetails details = new RosterDetails(
                location == null ? null : location.strip(), notes == null ? null : notes.strip(), List.of());
        if (details.location() != null && length(details.location()) > MAX_LOCATION_LENGTH) {
            throw new InvalidRosterException(
                    Reason.LOCATION_TOO_LONG, "roster location is too long", MAX_LOCATION_LENGTH);
        }
        if (details.notes() != null && length(details.notes()) > maxNotesLength) {
            throw new InvalidRosterException(Reason.NOTES_TOO_LONG, "roster notes are too long", maxNotesLength);
        }
        List<Integer> reminders = reminderMinutesBefore == null ? List.of() : reminderMinutesBefore;
        for (Integer minutes : reminders) {
            if (minutes == null || minutes < -MAX_REMINDER_MINUTES_AFTER || minutes > MAX_REMINDER_MINUTES_BEFORE) {
                throw new InvalidRosterException(Reason.INVALID_REMINDER, "reminder offset is out of range");
            }
        }
        return new RosterDetails(
                details.location(),
                details.notes(),
                reminders.stream().distinct().toList());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static int length(String value) {
        return value.codePointCount(0, value.length());
    }
}
