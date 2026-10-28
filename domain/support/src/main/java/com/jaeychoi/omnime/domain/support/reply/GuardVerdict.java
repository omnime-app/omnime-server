package com.jaeychoi.omnime.domain.support.reply;

import java.util.Map;

/** 나가는 문 검사 결과. 걸린 것이 없어야 보낸다. */
public record GuardVerdict(Map<GuardHit, Integer> hits) {
    public GuardVerdict {
        hits = Map.copyOf(hits);
    }

    public boolean allowed() {
        return hits.isEmpty();
    }
}
