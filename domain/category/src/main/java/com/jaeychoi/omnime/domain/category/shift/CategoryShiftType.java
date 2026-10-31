package com.jaeychoi.omnime.domain.category.shift;

import java.time.LocalTime;
import java.util.UUID;

import com.jaeychoi.omnime.domain.category.shift.InvalidShiftTypeException.Reason;
import com.jaeychoi.omnime.support.common.ShiftClock;

/**
 * 근무 종류의 근무 시간대 하나(D 데이 07:00~15:00). 모양과 규칙은 모임 근무 시간대와 같다 — 앱이 같은 화면(근무 시간대 목록)으로
 * 고친다. <b>끝이 시작보다 이르면 다음 날 끝난다</b>({@link ShiftClock}).
 *
 * @param code 약칭("D"). 달력 띠의 "근무 · D"에 보인다. 한 종류 안에서 겹치지 않는다(대소문자를 가리지 않는다)
 * @param breakMinutes 휴게 시간(분). 근무 길이보다 짧다
 * @param night 야간 근무. 비어 오면 시각으로 정한다({@link ShiftClock#autoNight})
 * @param color 화면이 고른 색. 서버는 길이만 잰다(모임 근무 시간대와 같다)
 */
public record CategoryShiftType(
        UUID id,
        String name,
        String code,
        LocalTime start,
        LocalTime end,
        int breakMinutes,
        boolean night,
        String color) {

    static final int MAX_NAME_LENGTH = 20;
    static final int MAX_CODE_LENGTH = 3;
    static final int MAX_COLOR_LENGTH = 16;

    public CategoryShiftType {
        if (id == null) {
            throw new IllegalArgumentException("a shift type needs an id");
        }
        name = requireText(name, MAX_NAME_LENGTH, Reason.INVALID_NAME, "shift type name");
        code = requireText(code, MAX_CODE_LENGTH, Reason.INVALID_CODE, "shift type code");
        if (start == null || end == null) {
            throw new InvalidShiftTypeException(Reason.INVALID_TIME, "a shift type needs a start and an end");
        }
        start = start.withSecond(0).withNano(0);
        end = end.withSecond(0).withNano(0);
        if (start.equals(end)) {
            throw new InvalidShiftTypeException(Reason.INVALID_TIME, "a shift type needs a start and a different end");
        }
        if (breakMinutes < 0 || breakMinutes >= ShiftClock.lengthMinutes(start, end)) {
            throw new InvalidShiftTypeException(Reason.INVALID_BREAK, "break must be shorter than the shift");
        }
        if (color != null && (color.isBlank() || color.length() > MAX_COLOR_LENGTH)) {
            throw new InvalidShiftTypeException(Reason.INVALID_COLOR, "shift type color is too long");
        }
    }

    /** 야간을 정하지 않았으면({@code null}) 시각으로 정한다. id가 비어 있으면 새 시간대다. */
    public static CategoryShiftType of(
            UUID id,
            String name,
            String code,
            LocalTime start,
            LocalTime end,
            int breakMinutes,
            Boolean night,
            String color) {
        boolean resolved = night != null
                ? night
                : start != null && end != null && ShiftClock.autoNight(start.withSecond(0), end.withSecond(0));
        return new CategoryShiftType(
                id == null ? UUID.randomUUID() : id, name, code, start, end, breakMinutes, resolved, color);
    }

    /** 시작부터 끝까지(휴게 포함). */
    public int lengthMinutes() {
        return ShiftClock.lengthMinutes(start, end);
    }

    private static String requireText(String text, int maxLength, Reason reason, String what) {
        String stripped = text == null ? "" : text.strip();
        if (stripped.isEmpty() || stripped.codePointCount(0, stripped.length()) > maxLength) {
            throw new InvalidShiftTypeException(reason, what + " must be 1-" + maxLength + " characters");
        }
        return stripped;
    }
}
