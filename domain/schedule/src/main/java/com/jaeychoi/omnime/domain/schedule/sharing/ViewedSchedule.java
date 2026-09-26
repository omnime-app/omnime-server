package com.jaeychoi.omnime.domain.schedule.sharing;

import java.time.Instant;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.link.LiveLinkSpan;

/**
 * 한 사람이 보는 일정. {@code schedule}의 카테고리·알림은 <b>그 사람의 것</b>으로 갈아 끼워져 있고, 가린 칸은 비어 있다.
 *
 * @param memberCount 함께하는 사람 수(소유자 제외)
 * @param lastEdit 함께 보는 값의 마지막 수정. 공유하지 않거나 만든 뒤 바뀐 적 없으면 비어 있다
 * @param version 일정 행의 버전 — 앱이 수정할 때 실어 보내 그 사이 바뀐 것을 가른다
 * @param liveLink 켜진 링크. 소유자에게만 있다
 * @param hidden 이 사람에게 가린 칸. 하위 작업·회차 예외를 실을 때 거른다
 * @param ownerCategoryType 소유자 종류의 성격. 함께하는 사람에게만 있고, 소유자가 종류를 정하지 않았으면 비어 있다
 */
public record ViewedSchedule(
        Schedule schedule,
        ScheduleAccess access,
        int memberCount,
        LastEdit lastEdit,
        Long version,
        LiveLinkSpan liveLink,
        HiddenFields hidden,
        String ownerCategoryType) {

    public ViewedSchedule {
        hidden = hidden == null ? HiddenFields.none() : hidden;
    }

    /** 공유 중 — 함께하는 사람이 있거나, 켜진 링크가 있거나(소유자), 내가 함께하는 사람이다. */
    public boolean isShared() {
        return memberCount > 0 || liveLink != null || !access.isOwner();
    }

    public boolean hasLiveLink() {
        return liveLink != null;
    }

    public Instant liveLinkUntil() {
        return liveLink == null ? null : liveLink.until();
    }
}
