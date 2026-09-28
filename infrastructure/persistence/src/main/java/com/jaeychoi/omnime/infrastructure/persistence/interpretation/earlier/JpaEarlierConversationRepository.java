package com.jaeychoi.omnime.infrastructure.persistence.interpretation.earlier;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierConversationRepository;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierItem;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 요청마다 모델이 본 앞 턴의 번호 표. 잡 id가 행의 id라 다시 남기면 같은 행을 고친다({@code save}가 있는 id를 합친다) — 실패해 다시
 * 돈 시도가 부딪히지 않는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaEarlierConversationRepository implements EarlierConversationRepository {

    private final InterpretationJobEarlierJpaRepository earlier;

    @Override
    public void save(UUID jobId, List<EarlierItem> items) {
        earlier.save(InterpretationJobEarlierEntity.of(jobId, items));
    }

    @Override
    public List<EarlierItem> findByJobId(UUID jobId) {
        return earlier.findById(jobId)
                .map(InterpretationJobEarlierEntity::toDomain)
                .orElse(List.of());
    }
}
