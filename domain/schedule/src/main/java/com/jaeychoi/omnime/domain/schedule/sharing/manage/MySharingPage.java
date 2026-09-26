package com.jaeychoi.omnime.domain.schedule.sharing.manage;

import java.util.List;

/** @param nextCursor 다음 줄이 있으면 그 커서. 없으면 비어 있다 */
public record MySharingPage(List<MySharedSchedule> content, String nextCursor) {

    public boolean hasNext() {
        return nextCursor != null;
    }
}
