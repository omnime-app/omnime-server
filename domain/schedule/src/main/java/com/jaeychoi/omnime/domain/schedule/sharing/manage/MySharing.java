package com.jaeychoi.omnime.domain.schedule.sharing.manage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** 한 사람의 공유 전부 — 공유 관리, 한도 시트, 탈퇴 정리. */
public interface MySharing {

    /**
     * 내가 공유 중인 일정, 시작이 이른 순({@code startAt, id}). 이미 지난 일정이 앞에 와서 멈출 것을 고르기 쉽다.
     *
     * @param after 이 줄 뒤부터. 비어 있으면 처음부터
     */
    List<SharedEntry> owned(UUID userId, Instant now, SharingCursor after, int limit);

    /** 공유받은 일정, 같은 순서. */
    List<SharedEntry> received(UUID userId, SharingCursor after, int limit);

    SharingSummary summaryOf(UUID userId, Instant now);

    /**
     * 내가 켜 둔 링크를 전부 끈다(끄기 전까지 켜 둔 것도). 끈 수. 공유를 끝내는 것이 아니라 함께하는 사람은 남고, 꺼진 링크는
     * 정리 작업이 7일 뒤에 지운다.
     */
    int revokeAllLinksOf(UUID ownerId, Instant now);

    /**
     * 탈퇴 — 내가 만든 링크를 <b>전부 지우고</b>(켜진 것·꺼진 것·끝난 것 모두 — 공유가 끝나면 그 일정의 링크는 남기지 않는다), 내
     * 일정에서 함께하던 사람을 빼고(그 사람들 캘린더에서 사라진다), 내가 함께하던 자리에서 나간다. 여러 번 불려도 같다.
     */
    void forget(UUID userId);
}
