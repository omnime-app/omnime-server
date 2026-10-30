package com.jaeychoi.omnime.domain.roster.solve;

import com.jaeychoi.omnime.domain.roster.Roster;

/**
 * 계산이 끝났다는 알림 — 모임장에게(화면 4절 "화면을 떠나도 계산은 이어지고 끝나면 알림"). 대안 다섯 계산과 신청 마감의 부족만 알린다.
 * 커밋된 뒤에만, 계산 하나에 한 번 보낸다(열쇠 {@code team:roster:{근무표}:run:{계산}}).
 */
public interface RosterSolveEvents {

    void finished(Roster roster, RosterSolveRun run, int candidateCount);
}
