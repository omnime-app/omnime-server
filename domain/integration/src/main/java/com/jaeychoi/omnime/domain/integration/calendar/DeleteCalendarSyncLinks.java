package com.jaeychoi.omnime.domain.integration.calendar;

import java.util.Collection;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 앱이 미러를 지웠을 때 남은 링크를 정리한다. 링크만 지우고 일정은 건드리지 않는다 — 삭제를 어디까지
 * 전파할지는 제공자마다 다르고, 링크는 그 판단을 담지 않는다.
 *
 * <p>id를 묶음으로 받는다. 지울 링크는 올릴 링크와 같은 대조 한 번에서 함께 나오므로 요청도 하나여야
 * 하고, 하나씩 지우면 그 수만큼 왕복이 든다. 남의 링크와 없는 id는 조용히 지나가 두 번 불려도 같은
 * 결과가 된다.
 */
@RequiredArgsConstructor
public class DeleteCalendarSyncLinks {

    /**
     * id는 요청 본문이 아니라 질의 문자열로 온다. DELETE 본문은 중간 경로가 실어 나른다는 보장이 없다.
     * 대신 URL 길이에 걸리므로 {@link UpsertCalendarSyncLinks#MAX_LINKS}보다 낮다 — UUID 하나가 37자라
     * 100개면 요청 줄이 4KB 안쪽이고, 서버 기본 상한(8KB)에 여유가 남는다.
     */
    public static final int MAX_IDS = 100;

    private final CalendarSyncLinkRepository links;

    public void delete(UUID userId, Collection<UUID> ids) {
        if (ids.size() > MAX_IDS) {
            throw new TooManyCalendarSyncLinksException(ids.size(), MAX_IDS);
        }
        if (ids.isEmpty()) {
            return;
        }
        links.deleteAllByUserIdAndIdIn(userId, ids);
    }
}
