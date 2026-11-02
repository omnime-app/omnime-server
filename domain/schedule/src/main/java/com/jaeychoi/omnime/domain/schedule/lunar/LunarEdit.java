package com.jaeychoi.omnime.domain.schedule.lunar;

/**
 * 수정이 음력 날을 어떻게 하나 — 그대로 두기·새 값·지우기(양력으로). 부분 수정이라 {@code null} 하나로는 "그대로"와 "지우기"를 가를 수 없다.
 *
 * <p>그대로 두는 수정이 시작 날을 옮기면 일정이 새 날의 음력 날을 따른다({@code Schedule#applying}) — 음력 일정은 음력으로 남는다.
 *
 * @param value 새 음력 날({@link #set}일 때만)
 * @param clear 음력 곁 줄을 지운다(양력으로)
 */
public record LunarEdit(ScheduleLunar value, boolean clear) {

    public static final LunarEdit KEEP = new LunarEdit(null, false);
    public static final LunarEdit CLEAR = new LunarEdit(null, true);

    public LunarEdit {
        if (value != null && clear) {
            throw new IllegalArgumentException("a lunar edit either sets or clears");
        }
    }

    public static LunarEdit set(ScheduleLunar value) {
        return value == null ? CLEAR : new LunarEdit(value, false);
    }

    public boolean keeps() {
        return value == null && !clear;
    }
}
