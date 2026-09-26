package com.jaeychoi.omnime.domain.schedule.sharing;

import java.time.Instant;

import com.jaeychoi.omnime.domain.schedule.sharing.link.LiveLinkSpan;

/**
 * 목록 한 줄에 붙는 공유 표시. 공유하지 않는 일정에는 없다 — 소유자에게는 함께하는 사람이나 켜진 링크가 있는 일정, 함께하는
 * 사람에게는 들어온 일정.
 *
 * @param role 보는 사람의 자리
 * @param memberCount 함께하는 사람 수(소유자 제외)
 * @param liveLink 켜진 링크. 소유자에게만 있다(함께하는 사람에게는 비어 있다)
 * @param hidden 보는 사람에게 가린 칸. 소유자에게는 비어 있다 — 응답을 거를 때 쓰고 싣지는 않는다
 */
public record SharingBadge(ScheduleRole role, int memberCount, LiveLinkSpan liveLink, HiddenFields hidden) {

    public SharingBadge {
        hidden = hidden == null ? HiddenFields.none() : hidden;
    }

    public SharingBadge(ScheduleRole role, int memberCount) {
        this(role, memberCount, null, HiddenFields.none());
    }

    public boolean hasLiveLink() {
        return liveLink != null;
    }

    /** 켜진 링크가 언제까지인지. 켜진 링크가 없거나 끄기 전까지 켜 두는 링크가 있으면 비어 있다. */
    public Instant liveLinkUntil() {
        return liveLink == null ? null : liveLink.until();
    }
}
