package com.jaeychoi.omnime.domain.roster.publish;

import java.util.List;
import java.util.UUID;

/**
 * 게시가 한 사람에게 알릴 것 — 한 사람에게 게시 한 번에 한 통이다(같은 알림 두 번 금지).
 *
 * @param workDays 이 게시에서 이 사람의 근무 날 수({@link Kind#PUBLISHED})
 * @param changes 바뀐 날들({@link Kind#CHANGED}), 날짜 차례
 */
public record RosterNotice(UUID userId, Kind kind, int workDays, List<ShiftDayChange> changes) {

    public RosterNotice {
        changes = List.copyOf(changes);
    }

    public enum Kind {
        /** 근무표가 올라왔다 — 처음 게시, 또는 그 뒤 새로 들어온 멤버. */
        PUBLISHED,
        /** 내 근무가 바뀌었다. */
        CHANGED,
        /** 근무표에서 빠졌다 — 남은 근무가 캘린더에서 사라진다. */
        REMOVED
    }
}
