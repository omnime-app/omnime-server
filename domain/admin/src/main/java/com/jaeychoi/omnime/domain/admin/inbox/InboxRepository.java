package com.jaeychoi.omnime.domain.admin.inbox;

import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 처리함 읽기. 커서는 {@code (created_at, id)}이고 차례는 {@link InboxQuery#oldestFirst()}가 정한다. 열린 칸·닫힌 칸마다 그 상태만 드는 부분
 * 색인이 같은 모양으로 있어 넘길 때마다 색인 앞쪽만 읽는다.
 */
public interface InboxRepository {

    /** {@link InboxItem#waitedSeconds()}는 채우지 않는다(0). 셈은 유스케이스가 한다. */
    CursorPage<InboxItem> findPage(InboxQuery query);
}
