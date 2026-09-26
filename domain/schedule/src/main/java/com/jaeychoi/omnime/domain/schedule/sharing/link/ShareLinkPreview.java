package com.jaeychoi.omnime.domain.schedule.sharing.link;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

/**
 * 링크를 연 사람이 참여하기 전에 보는 것.
 *
 * @param schedule 소유자의 일정. 메모(설명)는 응답에 싣지 않는다 — 참여한 뒤에 보인다. 이 링크가 가리는 칸(메모·장소)은 이미
 *     비어 있다
 * @param ownerName 공유한 사람의 닉네임. 익명화된 사람이면 비어 있다
 * @param myRole 이미 들어와 있으면 그 자리(소유자면 OWNER). 아니면 비어 있다
 * @param seatsUsed 함께하는 사람 수(소유자 제외)
 * @param seatsLimit 함께할 수 있는 사람 수. 다 찼어도 미리보기는 열린다 — 화면이 "다 찼어요"를 미리 보여 준다
 * @param linkJoined 이 링크로 들어와 지금 함께하는 사람 수
 */
public record ShareLinkPreview(
        ShareLink link,
        Schedule schedule,
        String ownerName,
        ScheduleRole myRole,
        int seatsUsed,
        int seatsLimit,
        int linkJoined) {

    /** 이 링크로 더 들어올 수 있는 사람 수 — 일정의 남은 자리와 링크의 남은 자리 중 작은 것. 0보다 작지 않다. */
    public int seatsLeft() {
        int left = seatsLimit - seatsUsed;
        if (link.maxJoins() != null) {
            left = Math.min(left, link.maxJoins() - linkJoined);
        }
        return Math.max(0, left);
    }

    /** 자리를 막는 쪽이 링크인가 — 링크의 남은 자리가 일정의 남은 자리보다 적다. */
    public boolean limitedByLink() {
        return link.maxJoins() != null && link.maxJoins() - linkJoined < seatsLimit - seatsUsed;
    }
}
