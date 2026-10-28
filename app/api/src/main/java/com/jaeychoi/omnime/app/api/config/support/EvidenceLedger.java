package com.jaeychoi.omnime.app.api.config.support;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.jaeychoi.omnime.domain.support.investigate.Evidence;
import com.jaeychoi.omnime.domain.support.ops.OpsMasking;

/**
 * 조사 실행 한 번의 근거 장부. 도구가 돌려준 줄마다 서버가 번호({@code e1}…)를 매긴다 — 모델은 번호를 지을 수 없고, 지어낸 번호는
 * {@link com.jaeychoi.omnime.domain.support.investigate.EvidenceCheck}에서 걸러진다. 열쇠는 대화 id(= 건 id).
 */
public final class EvidenceLedger {

    private final Map<UUID, List<Evidence>> ledgers = new ConcurrentHashMap<>();

    synchronized String register(UUID caseId, String source, Optional<Instant> at, String text) {
        List<Evidence> ledger = ledgers.computeIfAbsent(caseId, id -> new ArrayList<>());
        String id = "e" + (ledger.size() + 1);
        ledger.add(new Evidence(id, source, at, OpsMasking.mask(text)));
        return id;
    }

    synchronized List<Evidence> take(UUID caseId) {
        List<Evidence> ledger = ledgers.remove(caseId);
        return ledger == null ? List.of() : List.copyOf(ledger);
    }

    void clear(UUID caseId) {
        ledgers.remove(caseId);
    }
}
