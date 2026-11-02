package com.jaeychoi.omnime.domain.admin.inbox;

import java.util.List;

/**
 * 처리함의 두 칸. 열린 건은 <b>오래 기다린 차례</b>(만든 때 오름), 닫힌 건은 <b>최근 차례</b>(만든 때 내림)로 넘긴다 — 닫힌 건을 오래된 것부터
 * 보이면 첫 장이 몇 달 전 건으로 찬다.
 *
 * <p>상태 이름은 {@code domain:support}의 {@code CaseState} 그대로다(도메인끼리 잇지 않으므로 글자로 든다). 열린 것·닫힌 것의 갈림도 그쪽
 * {@code CaseState#closed()}와 같다.
 */
public enum InboxView {
    OPEN(List.of("TRIAGING", "AWAITING", "DECIDING", "INVESTIGATING")),
    CLOSED(List.of("AUTO_REPLIED", "CONFIRMED", "DISMISSED"));

    private final List<String> states;

    InboxView(List<String> states) {
        this.states = states;
    }

    public List<String> states() {
        return states;
    }

    public boolean oldestFirst() {
        return this == OPEN;
    }

    /** 이 상태가 든 칸. 모르는 상태면 비어 있다. */
    static InboxView of(String state) {
        for (InboxView view : values()) {
            if (view.states.contains(state)) {
                return view;
            }
        }
        return null;
    }
}
