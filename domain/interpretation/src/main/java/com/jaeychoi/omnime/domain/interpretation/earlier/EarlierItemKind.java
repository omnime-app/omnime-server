package com.jaeychoi.omnime.domain.interpretation.earlier;

/** 앞 턴의 번호가 가리키는 것의 종류. 번호 표({@link EarlierItem})에 id와 함께 남는다. */
public enum EarlierItemKind {
    /** 확정 일정 — 보기의 답이 보여 준 일정, 수락한 새 일정, 변경·취소가 가리킨 일정. */
    SCHEDULE,
    /** 아직 수락하지 않은 새 일정 제안. 달력에 없으니 찾을 일정이 없다 — 고쳐 말하면 초안을 고친 새 제안이 된다. */
    PROPOSAL,
    /**
     * 이번 말에서 사용자가 {@code #}으로 <b>골라 집은</b> 일정. 사용자가 직접 정한 대상이라 고칠 수 없게 됐어도 다른 일정을 찾아
     * 대신하지 않는다 — 왜 안 되는지를 알린다.
     */
    PICKED
}
