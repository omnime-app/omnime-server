package com.jaeychoi.omnime.domain.roster.ask;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 물어보기 저장소. 지우지 않는다 — 답한 것도 남는다. */
public interface RosterAsks {

    void insert(RosterAsk ask);

    Optional<RosterAsk> find(UUID askId);

    /** 그 칸(사람·날·근무)에 대기 중인 물어보기. 한 칸에 하나뿐이다. */
    Optional<RosterAsk> pending(UUID rosterId, UUID userId, LocalDate date, String shiftId);

    /** 근무표의 물어보기, 최근 것부터. */
    List<RosterAsk> listByRoster(UUID rosterId);

    /** 대기 중일 때만 바꾼다. @return 바꿨으면 참 — 이미 답했거나 닫혔으면 거짓 */
    boolean answer(UUID askId, AskStatus status, Instant now);
}
