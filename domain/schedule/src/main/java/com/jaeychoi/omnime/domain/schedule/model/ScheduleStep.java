package com.jaeychoi.omnime.domain.schedule.model;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleStepTitleException;

/**
 * 할 일 하나를 이루는 단계.
 *
 * <p><b>단계에는 날짜가 없다.</b> 단계마다 날이 생기면 그것은 그냥 일정 여러 개이고 달력에 여러 줄이
 * 뜬다 — 묶은 까닭이 사라진다. 날은 위의 마감 하나뿐이다.
 *
 * <p>그래서 {@code schedules}가 아니라 자기 표에 산다. 일정 조회는 전부 날짜로 거르므로 날짜 없는 행이
 * 섞이면 모든 질의에 "단계는 빼고"가 붙어야 하고, 한 군데만 빠뜨리면 달력에 단계가 일정으로 뜬다.
 *
 * @param doneAt 체크한 시각. {@code null}이면 아직 안 한 것이다
 */
public record ScheduleStep(UUID id, String title, int sortOrder, OffsetDateTime doneAt) {

    /** 제목이 담기는 컬럼의 폭. 여기서 막지 않으면 DB가 쓰기를 거절한다. */
    private static final int MAX_TITLE_LENGTH = 255;

    public ScheduleStep {
        title = validatedTitle(title);
    }

    public boolean isDone() {
        return doneAt != null;
    }

    private static String validatedTitle(String title) {
        String trimmed = title == null ? "" : title.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_TITLE_LENGTH) {
            throw new InvalidScheduleStepTitleException(title);
        }
        return trimmed;
    }
}
