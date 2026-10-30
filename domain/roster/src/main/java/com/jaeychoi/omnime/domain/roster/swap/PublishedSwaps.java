package com.jaeychoi.omnime.domain.roster.swap;

import java.util.Map;

import com.jaeychoi.omnime.domain.roster.CellKey;

/**
 * 게시된 표의 칸에 다는 근무 바꾸기(근무 바꾸기 서버 설계 7절 "보기").
 *
 * @param open 칸마다 진행 중인 바꾸기 — 그 요청의 요청한 사람·상대·모임장에게만 있다
 * @param applied 칸마다 그 칸을 바꾼 요청 — "바뀐 칸"(테두리와 "12월 10일 민지 ↔ 서연 맞교환"). 표를 보는 사람 모두에게
 */
public record PublishedSwaps(Map<CellKey, RosterSwap> open, Map<CellKey, RosterSwap> applied) {

    public static final PublishedSwaps NONE = new PublishedSwaps(Map.of(), Map.of());

    public PublishedSwaps {
        open = Map.copyOf(open);
        applied = Map.copyOf(applied);
    }
}
