package com.jaeychoi.omnime.domain.admin.queue;

import java.time.Instant;
import java.util.List;

/**
 * 큐 목록 한 장. 넘김이 없다 — 상태판에서 줄을 눌러 "지금 무엇이 밀려 있나"를 보는 목록이라 오래된 것부터 {@code limit}줄까지만 준다.
 *
 * @param readAt 읽은 때. 콘솔은 이것과 줄의 시각으로 기다린 시간을 센다
 * @param limit 이 목록의 상한
 * @param more 상한 밖에 줄이 더 있다
 */
public record OpsQueuePage<T>(Instant readAt, int limit, boolean more, List<T> rows) {

    public OpsQueuePage {
        rows = List.copyOf(rows);
    }

    /** 상한보다 한 줄 더 읽은 결과를 자른다. 따로 세지 않고 "더 있나"를 안다. */
    static <T> OpsQueuePage<T> of(Instant readAt, int limit, List<T> fetched) {
        boolean more = fetched.size() > limit;
        return new OpsQueuePage<>(readAt, limit, more, more ? fetched.subList(0, limit) : fetched);
    }
}
