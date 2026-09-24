package com.jaeychoi.omnime.domain.interpretation.proposal.exception;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * "이번 회차만" 반영을 이 대상에 할 수 없다. 대상이 여럿이면 이 대상만 실패로 돌려주고 나머지는 반영한다.
 *
 * <ul>
 *   <li>{@link Kind#UNKNOWN} — 어느 회차인지 모른다(찾을 때 고정하지 못했고 앱도 날짜를 보내지 않았다).
 *   <li>{@link Kind#GONE} — 그 회차가 이미 지워졌거나 규칙이 바뀌어 더는 회차가 아니다.
 *   <li>{@link Kind#CATEGORY_ONLY} — 종류만 바꾸는 변경인데, 종류는 회차마다 둘 수 없다.
 * </ul>
 */
public class OccurrenceTargetException extends DomainException {

    public enum Kind {
        UNKNOWN,
        GONE,
        CATEGORY_ONLY
    }

    private final Kind kind;

    public OccurrenceTargetException(UUID scheduleId, Kind kind) {
        super("Cannot apply to one occurrence of schedule " + scheduleId + ": " + kind);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
