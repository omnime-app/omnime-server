package com.jaeychoi.omnime.domain.schedule.model;

import java.time.LocalDate;
import java.util.UUID;

/**
 * 개인 근무 — 근무 종류의 일정이 넣을 때 고른 근무 시간대와 그때의 약칭·이름·색(개인 근무 서버 설계 2-3).
 *
 * <p><b>약칭·이름·색은 넣을 때의 값이다.</b> 시간대를 나중에 고치거나 지워도 이미 넣은 근무는 "근무 · N" 그대로 보인다(근무표의 "틀을
 * 고쳐도 근무표는 그대로"와 같은 원칙).
 *
 * <p>{@code breakMinutes}(휴게, 분)도 넣을 때 값으로 복사한다 — 앱의 근무 시간 합계(길이 − 휴게)가 시간대를 나중에 고쳐도 지난 근무에서
 * 바뀌지 않게. 이 칸이 생기기 전에 넣은 근무 중 그때 이미 시간대가 지워진 것은 값을 알 수 없어 비어 있다({@code null}).
 *
 * <p>{@code date}는 근무 날 — 시작 시각을 그 일정의 시간대로 읽은 날짜다. 일정이 스스로 다시 센다({@link Schedule}의 생성 규칙) — 앱이
 * 보내지 않는다. 같은 날 같은 시간대 유니크의 재료다.
 *
 * <p>근무표가 만든 근무({@link Schedule#isRosterShift})와는 다른 것이다 — 이쪽은 내가 내 달력에 적은 개인 일정이고 마음대로 고친다.
 *
 * <p>저장은 근무 곁 줄({@code schedule_shifts}: 시간대·그때의 revision·근무 날)이고, 약칭·이름·색·휴게는 그 revision의 시간대 값에서 읽는다
 * (재설계 PR-C) — 시간대를 고쳐도 지난 근무는 넣을 때의 revision을 가리켜 그대로다. 시간대 id가 비어 있으면 앱에서 고를 수 없는 시간대(종류째
 * 지웠거나 옮기기 전에 지운 시간대)다.
 *
 * <p>연장은 여기 없다 — 근무 일정 + 사람 단위의 따로 된 표다({@code ShiftOvertimes}). 모임 근무도 같은 표를 쓴다.
 */
public record PersonalShift(UUID typeId, String code, String name, String color, Integer breakMinutes, LocalDate date) {

    /** 외부 캘린더 제목에서 이름과 약칭 사이. 앱의 띠 글자 "근무 · N"과 같다. */
    public static final String TITLE_SEPARATOR = " · ";

    public PersonalShift {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("a personal shift keeps the code it was made with");
        }
        if (breakMinutes != null && breakMinutes < 0) {
            throw new IllegalArgumentException("a break cannot be negative");
        }
    }

    /** 근무 시간대에서 그때의 값(휴게 포함)을 복사한다. 날짜는 일정이 시작 시각으로 채운다. */
    public static PersonalShift copyOf(UUID typeId, String code, String name, String color, int breakMinutes) {
        return new PersonalShift(typeId, code, name, color, breakMinutes, null);
    }

    PersonalShift on(LocalDate day) {
        return new PersonalShift(typeId, code, name, color, breakMinutes, day);
    }

    /** 같은 날 같은 시간대인가 — 유니크와 같은 판정. 시간대를 지운 근무는 어느 것과도 겹치지 않는다. */
    public boolean sameSlotAs(UUID otherTypeId, LocalDate otherDate) {
        return typeId != null && typeId.equals(otherTypeId) && date != null && date.equals(otherDate);
    }

    /**
     * 외부 캘린더(애플 ‘Omnime’ 캘린더)에 적는 제목 — "근무 · N"(Q5 ①). 밖에서도 D·N이 갈린다. 서버 제목에는 약칭을 붙여 저장하지
     * 않는다 — 고칠 때마다 약칭이 한 번 더 붙는다.
     */
    public String exportTitle(String title) {
        return title + TITLE_SEPARATOR + code;
    }

    /**
     * 외부 캘린더에서 다시 읽은 제목에서 끝의 " · {약칭}"을 뗀다. 밖에서 고친 것을 들여올 때 "근무 · N · N"이 되지 않게. 끝이 그
     * 약칭이 아니면 그대로 둔다 — 밖에서 제목을 통째로 바꾼 것이다. 떼고 남는 것이 없으면 그대로 둔다(빈 제목은 받지 않는다).
     */
    public static String importedTitle(String title, String code) {
        if (title == null || code == null) {
            return title;
        }
        String suffix = TITLE_SEPARATOR + code;
        if (!title.endsWith(suffix) || title.length() == suffix.length()) {
            return title;
        }
        String stripped = title.substring(0, title.length() - suffix.length());
        return stripped.isBlank() ? title : stripped;
    }
}
