package com.jaeychoi.omnime.domain.schedule.sharing.together;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;

/**
 * 함께하는 챌린지에서 일어난 일. 알림은 이 모듈이 모르는 일이라 {@code app:api}가 받아 보낸다. 보내다 실패해도 체크는
 * 그대로다 — 받는 쪽이 삼킨다.
 */
public interface TogetherEvents {

    /**
     * 누가 체크했고 아직 모두는 아니다.
     *
     * @param checkedInOrder 그 회차에 셀 사람 중 체크한 사람, 체크한 순
     * @param waiting 아직 안 한 사람
     */
    void checked(Schedule schedule, LocalDate date, UUID actor, List<UUID> checkedInOrder, List<UUID> waiting);

    /** 방금 모두 해냈다. */
    void completed(Schedule schedule, LocalDate date, List<UUID> participants);

    static TogetherEvents none() {
        return new TogetherEvents() {
            @Override
            public void checked(
                    Schedule schedule, LocalDate date, UUID actor, List<UUID> checkedInOrder, List<UUID> waiting) {}

            @Override
            public void completed(Schedule schedule, LocalDate date, List<UUID> participants) {}
        };
    }
}
