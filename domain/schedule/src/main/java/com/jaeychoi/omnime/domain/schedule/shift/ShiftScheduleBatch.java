package com.jaeychoi.omnime.domain.schedule.shift;

import java.util.List;
import java.util.UUID;

/**
 * 근무 여러 날 만들기 한 번. 모든 날에 같은 제목·장소·메모·미리 알림이 들어간다(화면 4-2).
 *
 * @param title 비면 그 순간의 종류 이름
 * @param description 길이 규칙을 지난 메모
 */
public record ShiftScheduleBatch(
        UUID categoryId,
        String timezone,
        String title,
        String location,
        String description,
        List<Integer> reminderMinutesBeforeList,
        List<ShiftDay> days) {

    public ShiftScheduleBatch {
        reminderMinutesBeforeList =
                reminderMinutesBeforeList == null ? List.of() : List.copyOf(reminderMinutesBeforeList);
        days = days == null ? List.of() : List.copyOf(days);
    }
}
