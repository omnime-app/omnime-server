package com.jaeychoi.omnime.domain.interpretation.proposal.undo;

import java.util.UUID;

/**
 * 제안으로 지운 일정 하나의 <b>전체 사본</b>. 되돌리기가 이것으로 일정을 새로 만든다.
 *
 * <p>{@code copy}는 이 모듈이 읽지 않는 덩어리다 — 일정의 모양(제목·시각·알림·반복·하위 작업·완료 기록…)은
 * {@code domain:schedule}의 것이고, 그것을 담고 되살리는 일은 {@link CancelledScheduleArchive}를 채우는 쪽이 한다.
 * 여기서는 어느 일정의 사본인지만 안다. 사용자가 쓴 글이 들어 있어 저장할 때 봉인한다.
 */
public record CancelledSchedule(UUID scheduleId, String copy) {

    public CancelledSchedule {
        if (scheduleId == null || copy == null || copy.isBlank()) {
            throw new IllegalArgumentException("a cancelled schedule needs its id and its copy");
        }
    }
}
