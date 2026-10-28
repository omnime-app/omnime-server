package com.jaeychoi.omnime.domain.support;

/**
 * 건 하나의 상태. 열린 상태(분류 중·기다림·처리 중·조사 중)에서만 버튼과 중간 안내가 먹고, 닫힌 상태(자동 답함·확인함·무시함)에서는
 * 아무것도 하지 않는다 — 문의 하나·신고 하나에 마지막 답은 하나다(기획 2026-10-28).
 */
public enum CaseState {
    /** 분류 에이전트를 기다린다. */
    TRIAGING,
    /** 자동으로 답하고 닫았다. */
    AUTO_REPLIED,
    /** 운영자의 버튼을 기다린다. */
    AWAITING,
    /** 버튼 하나를 실행하는 중이다. 두 번 누르기를 막는 자리다. */
    DECIDING,
    /** 조사 에이전트를 기다린다. 끝나면 다시 AWAITING이다. */
    INVESTIGATING,
    /** [확인]·[답변]으로 마지막 답을 보내고 닫았다. */
    CONFIRMED,
    /** [무시]로 마지막 답을 보내고 닫았다. */
    DISMISSED;

    public boolean closed() {
        return this == AUTO_REPLIED || this == CONFIRMED || this == DISMISSED;
    }

    /** 중간 안내를 보낼 수 있는가 — 사람이 붙잡고 있는 열린 건만. */
    public boolean acceptsProgressNote() {
        return this == AWAITING || this == INVESTIGATING;
    }
}
