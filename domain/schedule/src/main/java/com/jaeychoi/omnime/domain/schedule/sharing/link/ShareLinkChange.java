package com.jaeychoi.omnime.domain.schedule.sharing.link;

import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

/**
 * 켜진 링크에서 고칠 수 있는 것. 비운 칸은 그대로 둔다. <b>기간은 고치지 않는다</b> — 이미 보낸 "4:25까지"라는 약속이라, 다른
 * 기간은 새 링크로 만든다. 인원도 여기서 고치지 않는다.
 *
 * @param role 비어 있으면 그대로
 * @param label 비어 있으면 그대로, 빈 글이면 이름을 지운다
 * @param hidden 비어 있으면 그대로, 빈 목록이면 전부 보여 준다
 */
public record ShareLinkChange(ScheduleRole role, String label, HiddenFields hidden) {

    public static ShareLinkChange role(ScheduleRole role) {
        return new ShareLinkChange(role, null, null);
    }
}
