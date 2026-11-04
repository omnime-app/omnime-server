package com.jaeychoi.omnime.domain.roster.manage;

import java.util.List;

import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.check.Shortage;

/**
 * 말로 바꿀 칸의 미리 보기({@link EditRosterCells#preview}) — 무엇이 바뀌고 바꾸면 무엇이 생기는지. 카드가 "바뀌기 전 → 뒤"와 빨간 줄을 이것으로
 * 그린다.
 *
 * @param published 게시된 근무표라 누르면 게시본에 바로 반영되고 바뀐 사람에게 알림이 간다. 거짓이면 다듬기에 들어간다
 * @param base 바꾸기 전 칸 — 게시된 근무표면 게시본, 아니면 다듬기
 * @param violations 바꾸면 새로 생기는 반드시 지킬 조건의 어김 — 있으면 "조건 무시하고 변경"로만 한다
 * @param shortages 바꾸면 새로 생기는 부족한 칸 — 비우기에서 나온다
 * @param accounts 칸·어김의 사람(근무 멤버 번호)을 회원 번호로 옮기는 짝
 */
public record CellEdit(
        Roster roster,
        boolean published,
        CellChange change,
        List<RosterAssignment> base,
        List<ConditionViolation> violations,
        List<Shortage> shortages,
        MemberAccounts accounts) {

    public CellEdit {
        base = List.copyOf(base);
        violations = List.copyOf(violations);
        shortages = List.copyOf(shortages);
    }

    public boolean breaksConditions() {
        return !violations.isEmpty();
    }
}
